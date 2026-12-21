"""Smoke test of the native Windows build: what reflection metadata could miss shows up only when the code runs.

Starts build/native/Berill on a throwaway profile (a development one, filled with sample data) and checks that
- the app comes up and starts its MCP server;
- every reading MCP tool answers through the native bridge, and a note can be written and deleted;
- the bundled plugin runtime runs a plugin and rejects one that breaks the plugin rules;
- the app's log has no errors.

Usage: python native-smoke.py <native folder> <plugin jar> [--keep]
"""

import json
import os
import re
import shutil
import sqlite3
import subprocess
import sys
import tempfile
import time
import zipfile
from pathlib import Path

START_TIMEOUT_S = 90
# With writing on, a new profile has the core tools and those of the sections on by default.
MIN_TOOLS = 40


def fail(message):
    print(f"FAILED: {message}")
    sys.exit(1)


class Bridge:
    def __init__(self, exe, home):
        self.process = subprocess.Popen(
            [str(exe), f"-Duser.home={home}", "--mcp"],
            stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
        )
        self.next_id = 0

    def send(self, message):
        self.process.stdin.write((json.dumps(message) + "\n").encode("utf-8"))
        self.process.stdin.flush()

    def rpc(self, method, params=None):
        self.next_id += 1
        self.send({"jsonrpc": "2.0", "id": self.next_id, "method": method, "params": params or {}})
        while True:
            line = self.process.stdout.readline()
            if not line:
                fail(f"the MCP bridge closed during {method}")
            reply = json.loads(line)
            if reply.get("id") == self.next_id:
                return reply

    def call(self, name, arguments=None):
        reply = self.rpc("tools/call", {"name": name, "arguments": arguments or {}})
        result = reply.get("result") or {}
        text = " ".join(part.get("text", "") for part in result.get("content", []))
        if reply.get("error") or result.get("isError"):
            fail(f"MCP tool {name} {json.dumps(arguments or {})} failed: {text[:400] or reply.get('error')}")
        return text

    def close(self):
        self.process.stdin.close()
        try:
            self.process.wait(20)
        except subprocess.TimeoutExpired:
            self.process.kill()


def check_mcp(exe, home):
    bridge = Bridge(exe, home)
    bridge.rpc("initialize", {
        "protocolVersion": "2025-06-18", "capabilities": {}, "clientInfo": {"name": "native-smoke", "version": "1"},
    })
    bridge.send({"jsonrpc": "2.0", "method": "notifications/initialized"})
    tools = {tool["name"]: tool for tool in bridge.rpc("tools/list")["result"]["tools"]}
    if len(tools) < MIN_TOOLS:
        fail(f"only {len(tools)} MCP tools")
    calls = 0
    for name in ["today", "weekly_review", "list_collections", "sync_status", "list_notes"]:
        bridge.call(name)
        calls += 1
    bridge.call("search", {"query": "a"})
    for name, tool in sorted(tools.items()):
        if not name.endswith("_read"):
            continue
        for collection in tool["inputSchema"]["properties"]["collection"]["enum"]:
            listed = bridge.call(name, {"action": "list", "collection": collection, "limit": 3})
            calls += 1
            found = re.search(r'"id"\s*:\s*"([^"]+)"', listed)
            if found:
                bridge.call(name, {"action": "get", "collection": collection, "id": found.group(1)})
                calls += 1
    created = bridge.call("create_note", {"title": "Smoke test", "body": "native"})
    note = re.search(r'"id"\s*:\s*"([^"]+)"', created).group(1)
    etag = re.search(r'"etag"\s*:\s*"([^"]+)"', bridge.call("read_note", {"id": note})).group(1)
    bridge.call("delete_note", {"id": note, "confirm": True, "etag": etag})
    bridge.close()
    print(f"MCP: {len(tools)} tools, {calls + 4} calls answered")


def run_plugin(folder, jar, entry):
    java = folder / "runtime" / "bin" / "java.exe"
    classpath = os.pathsep.join(str(path) for path in sorted((folder / "app").glob("*.jar")))
    process = subprocess.Popen(
        [str(java), "-Xmx160m", "-Djava.awt.headless=true", "-cp", classpath,
         "dev.akkraizen.berill.core.external.PluginRunnerMainKt"],
        stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
    )
    load = {"type": "load", "entry": entry, "language": "en", "code": str(jar)}
    process.stdin.write((json.dumps(load) + "\n").encode("utf-8"))
    process.stdin.flush()
    deadline = time.time() + 60
    try:
        while time.time() < deadline:
            line = process.stdout.readline()
            if not line:
                break
            message = json.loads(line)
            if message.get("type") == "loaded":
                return message
    finally:
        process.stdin.close()
        try:
            process.wait(10)
        except subprocess.TimeoutExpired:
            process.kill()
    fail(f"the plugin runner did not answer for {entry}: {process.stderr.read().decode('utf-8', 'replace')[-800:]}")


def rejected_plugin(work):
    """A plugin that touches java.io.File, which the plugin rules forbid: the runner must refuse it."""
    source = work / "Rejected.java"
    source.write_text('public class Rejected { static boolean go() { return new java.io.File("x").exists(); } }')
    javac = Path(os.environ["JAVA_HOME"]) / "bin" / "javac.exe" if "JAVA_HOME" in os.environ else "javac"
    subprocess.run([str(javac), "-d", str(work), str(source)], check=True)
    jar = work / "rejected.jar"
    with zipfile.ZipFile(jar, "w") as archive:
        archive.write(work / "Rejected.class", "Rejected.class")
    return jar


def check_plugins(folder, plugin_jar, work):
    loaded = run_plugin(folder, plugin_jar, json.loads(
        (plugin_jar.parents[2] / "berill-plugin.json").read_text(encoding="utf-8"))["entry"])
    if not loaded.get("ok"):
        fail(f"the sample plugin did not load: {loaded.get('error')}")
    refused = run_plugin(folder, rejected_plugin(work), "Rejected")
    if refused.get("ok") or "java.io.File" not in (refused.get("error") or ""):
        fail(f"the rule-breaking plugin was not refused as expected: {refused}")
    print("Plugins: the sample loads, the rule-breaking one is refused")


def enable_mcp(exe, home, profile):
    """The MCP server is off in a new profile: a first start creates the database, where the test turns it on."""
    database = profile / "berill.db"
    app = subprocess.Popen([str(exe), f"-Duser.home={home}"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        started = time.time()
        while not (profile / "logs" / "berill.log").is_file() or not database.is_file():
            if app.poll() is not None:
                fail(f"the app exited with {app.returncode} on its first start")
            if time.time() - started > START_TIMEOUT_S:
                fail("the app did not create its profile")
            time.sleep(0.5)
        time.sleep(3)
    finally:
        subprocess.run(["taskkill", "/PID", str(app.pid), "/T", "/F"], capture_output=True)
        app.wait(30)
    with sqlite3.connect(database) as db:
        for key in ("mcp.enabled", "mcp.writable"):
            db.execute("INSERT OR REPLACE INTO meta (key, value) VALUES (?, '1')", (key,))
    print("First start: profile created, MCP turned on with writing")


def main():
    folder = Path(sys.argv[1]).resolve()
    plugin_jar = Path(sys.argv[2]).resolve()
    keep = "--keep" in sys.argv
    exe = folder / "Berill.exe"
    if not exe.is_file():
        fail(f"{exe} not found")
    print(f"Native folder: {sum(f.stat().st_size for f in folder.rglob('*') if f.is_file()) / 2**20:.0f} MiB")
    work = Path(tempfile.mkdtemp(prefix="berill-smoke-"))
    home = work / "home"
    home.mkdir()
    profile = home / ".berill-dev"
    enable_mcp(exe, home, profile)
    app = subprocess.Popen([str(exe), f"-Duser.home={home}"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        started = time.time()
        while not (profile / "mcp-endpoint.json").is_file():
            if app.poll() is not None:
                fail(f"the app exited with {app.returncode} while starting")
            if time.time() - started > START_TIMEOUT_S:
                fail("the app did not start its MCP server")
            time.sleep(0.5)
        print(f"Start: MCP server up after {time.time() - started:.1f} s")
        check_mcp(exe, home)
        check_plugins(folder, plugin_jar, work)
    finally:
        subprocess.run(["taskkill", "/PID", str(app.pid), "/T", "/F"], capture_output=True)
        app.wait(30)
    log = profile / "logs" / "berill.log"
    errors = [line for line in log.read_text(encoding="utf-8", errors="replace").splitlines() if " ERROR " in line]
    if errors:
        fail("errors in the app's log:\n" + "\n".join(errors[:20]))
    print("Log: no errors")
    if keep:
        print(f"Kept {work}")
    else:
        shutil.rmtree(work, ignore_errors=True)
    print("Native smoke test passed")


if __name__ == "__main__":
    main()
