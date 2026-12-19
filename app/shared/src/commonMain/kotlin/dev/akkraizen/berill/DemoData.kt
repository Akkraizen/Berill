package dev.akkraizen.berill

import dev.akkraizen.berill.api.DataAccess
import dev.akkraizen.berill.api.ui.isoWeekId
import dev.akkraizen.berill.api.ui.mondayOfWeek
import dev.akkraizen.berill.api.ui.nowMillis
import dev.akkraizen.berill.api.ui.plusDays
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.core.BerillCore
import dev.akkraizen.berill.plugins.books.BooksPlugin
import dev.akkraizen.berill.plugins.books.data.Book
import dev.akkraizen.berill.plugins.books.data.BookStatus
import dev.akkraizen.berill.plugins.finance.FinancePlugin
import dev.akkraizen.berill.plugins.finance.data.Account
import dev.akkraizen.berill.plugins.finance.data.CategoryBudget
import dev.akkraizen.berill.plugins.finance.data.Operation
import dev.akkraizen.berill.plugins.finance.data.OperationKind
import dev.akkraizen.berill.plugins.finance.data.RecurringOperation
import dev.akkraizen.berill.plugins.habits.HabitsPlugin
import dev.akkraizen.berill.plugins.habits.data.HabitDef
import dev.akkraizen.berill.plugins.habits.data.PROBLEMS
import dev.akkraizen.berill.plugins.habits.data.TIMES
import dev.akkraizen.berill.plugins.health.HealthPlugin
import dev.akkraizen.berill.plugins.health.data.ActivityDay
import dev.akkraizen.berill.plugins.health.data.Intake
import dev.akkraizen.berill.plugins.health.data.IntakeStatus
import dev.akkraizen.berill.plugins.health.data.intakeId
import dev.akkraizen.berill.plugins.health.data.Medication
import dev.akkraizen.berill.plugins.health.data.MedicationKind
import dev.akkraizen.berill.plugins.health.data.SleepEntry
import dev.akkraizen.berill.plugins.health.data.VitalEntry
import dev.akkraizen.berill.plugins.health.data.VitalType
import dev.akkraizen.berill.plugins.health.data.WellbeingDay
import dev.akkraizen.berill.plugins.languages.LanguagesPlugin
import dev.akkraizen.berill.plugins.languages.data.Lesson
import dev.akkraizen.berill.plugins.languages.data.Word
import dev.akkraizen.berill.plugins.nutrition.NutritionPlugin
import dev.akkraizen.berill.plugins.nutrition.data.FoodEntry
import dev.akkraizen.berill.plugins.nutrition.data.MEAL_BREAKFAST
import dev.akkraizen.berill.plugins.nutrition.data.MEAL_DINNER
import dev.akkraizen.berill.plugins.nutrition.data.MEAL_LUNCH
import dev.akkraizen.berill.plugins.nutrition.data.MEAL_SNACK
import dev.akkraizen.berill.plugins.nutrition.data.WaterDay
import dev.akkraizen.berill.plugins.nutrition.data.WeightEntry
import dev.akkraizen.berill.plugins.planner.PlannerPlugin
import dev.akkraizen.berill.plugins.planner.data.BIRTHDAY
import dev.akkraizen.berill.plugins.planner.data.CalendarEvent
import dev.akkraizen.berill.plugins.planner.data.PlannerTask
import dev.akkraizen.berill.plugins.planner.data.Repeat
import dev.akkraizen.berill.plugins.planner.data.YEARLY
import dev.akkraizen.berill.plugins.projects.ProjectsPlugin
import dev.akkraizen.berill.plugins.projects.data.Milestone
import dev.akkraizen.berill.plugins.projects.data.Project
import dev.akkraizen.berill.plugins.projects.data.ProjectStatus
import dev.akkraizen.berill.plugins.projects.data.ProjectTask
import dev.akkraizen.berill.plugins.projects.data.TaskPriority
import dev.akkraizen.berill.plugins.recipes.data.RecipeCategory
import dev.akkraizen.berill.plugins.recipes.RecipesPlugin
import dev.akkraizen.berill.plugins.recipes.data.Recipe
import dev.akkraizen.berill.plugins.study.StudyPlugin
import dev.akkraizen.berill.plugins.study.data.StudyTask
import dev.akkraizen.berill.plugins.study.data.Subject
import dev.akkraizen.berill.plugins.watching.WatchingPlugin
import dev.akkraizen.berill.plugins.watching.data.MediaKind
import dev.akkraizen.berill.plugins.watching.data.Title
import dev.akkraizen.berill.plugins.watching.data.WatchStatus
import dev.akkraizen.berill.plugins.workouts.WorkoutsPlugin
import dev.akkraizen.berill.plugins.workouts.data.Cycle
import dev.akkraizen.berill.plugins.workouts.data.Exercise
import dev.akkraizen.berill.plugins.workouts.data.LoggedExercise
import dev.akkraizen.berill.plugins.workouts.data.LoggedSet
import dev.akkraizen.berill.plugins.workouts.data.Program
import dev.akkraizen.berill.plugins.workouts.data.Progression
import dev.akkraizen.berill.plugins.workouts.data.WorkoutDay
import dev.akkraizen.berill.plugins.workouts.data.WorkoutLog
import dev.akkraizen.berill.plugins.workouts.data.applyProgram
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonPrimitive
import dev.akkraizen.berill.plugins.projects.data.TaskStatus as ProjectTaskStatus
import dev.akkraizen.berill.plugins.study.data.TaskStatus as StudyTaskStatus

/**
 * Sample content for a development profile: every built-in plugin installed and filled with a few weeks of
 * believable data around today, so screens can be checked without touching real data.
 */
object DemoData {
  private const val SEEDED_KEY = "demo_data_seeded"

  /** Seeds once, and only into a profile that has no notes yet; returns whether it wrote anything. */
  fun seedIfEmpty(core: BerillCore, day: LocalDate = today()): Boolean {
    if (core.store.meta(SEEDED_KEY) != null || core.notes.all().isNotEmpty())
      return false
    seed(core, day)
    core.store.setMeta(SEEDED_KEY, day.toString())
    return true
  }

  fun seed(core: BerillCore, day: LocalDate = today()) {
    BerillPlugins.forEach { core.plugins.install(it.id) }
    val d = core.data
    notes(core)
    habits(d, day)
    planner(d, day)
    books(d, day)
    watching(d, day)
    finance(d, day)
    languages(d, day)
    recipes(d)
    study(d, day)
    projects(d, day)
    workouts(d, day)
    nutrition(d, day)
    health(d, day)
    core.finishOnboarding()
  }

  private fun LocalDate.at(offset: Int) = plusDays(offset).toString()

  private fun notes(core: BerillCore) {
    val note = { title: String, body: String -> core.notes.save(core.data.newId(), title, body) }
    note("Добро пожаловать в демо", "Это dev-профиль с демонстрационными данными.\n\nОн хранится в ~/.berill-dev и не связан с установленной сборкой. Чтобы начать заново, удалите эту папку.")
    note("Идеи на выходные", "- Съездить за город\n- Дочитать «Дюну»\n- Разобрать фотографии\n\n#идеи")
    note("Список покупок", "- [ ] Овсянка\n- [ ] Куриное филе\n- [x] Кофе\n- [ ] Бананы\n\n#дом")
    note("Заметки по проекту Berill", "Связано с [[Идеи на выходные]].\n\n## Что проверить\n- Просмотр программ по неделям\n- Hot Reload рядом со стабильной сборкой\n\n#работа")
  }

  private fun habits(d: DataAccess, day: LocalDate) {
    val habits = d.collection(HabitsPlugin.HABITS, HabitDef.serializer())
    val defs = listOf(
      HabitDef("Чтение", emoji = "📚", defaultDuration = 20, order = 0),
      HabitDef("Медитация", emoji = "🧘", defaultDuration = 10, order = 1),
      HabitDef("Задачи по алгоритмам", emoji = "🧠", defaultDuration = 2, unit = PROBLEMS, order = 2),
      HabitDef("Без сахара", emoji = "🍏", defaultDuration = 1, unit = TIMES, order = 3)
    ).map { d.newId().also { id -> habits.save(id, it) } to it }
    val days = d.raw(HabitsPlugin.HABIT_DAYS)
    for (back in 1..34) {
      val values = defs.mapIndexedNotNull { i, (id, def) ->
        val hit = (back * 7 + i * 3) % 10 < 7 - i
        if (hit)
          id to JsonPrimitive(def.defaultDuration)
        else
          null
      }.toMap()
      if (values.isNotEmpty())
        days.patch(day.at(-back), values)
    }
    days.patch(day.toString(), mapOf(defs[0].first to JsonPrimitive(defs[0].second.defaultDuration)))
  }

  private fun planner(d: DataAccess, day: LocalDate) {
    val tasks = d.collection(PlannerPlugin.TASKS, PlannerTask.serializer())
    val order = nowMillis()
    listOf(
      PlannerTask("Позвонить в сервис по поводу машины", date = day.toString(), order = order),
      PlannerTask("Оплатить интернет", date = day.toString(), done = true, order = order + 1),
      PlannerTask("Отправить отчёт", date = day.at(1), order = order + 2),
      PlannerTask("Записаться к стоматологу", date = day.at(2), deferredDates = listOf(day.at(-3)), order = order + 3),
      PlannerTask("Разобрать почту", date = day.at(-1), done = true, order = order + 4),
      PlannerTask("Спланировать отпуск", week = day.mondayOfWeek().isoWeekId(), order = order + 5),
      PlannerTask("Купить подарок маме", week = day.mondayOfWeek().isoWeekId(), order = order + 6)
    ).forEach { tasks.save(d.newId(), it) }
    val events = d.collection(PlannerPlugin.EVENTS, CalendarEvent.serializer())
    listOf(
      CalendarEvent("Созвон с командой", date = day.toString(), start = "11:00", end = "11:30", updatedAt = order),
      CalendarEvent("Тренировка", date = day.at(1), start = "19:00", end = "20:30", location = "Спортзал", updatedAt = order),
      CalendarEvent("Ужин с друзьями", date = day.at(3), start = "19:30", end = "22:00", location = "Кафе на набережной", updatedAt = order),
      CalendarEvent("Отпуск", date = day.at(20), endDate = day.at(27), updatedAt = order),
      CalendarEvent("День рождения Ани", date = LocalDate(1994, day.plusDays(9).month, day.plusDays(9).day).toString(),
        repeat = Repeat(YEARLY), kind = BIRTHDAY, birthYear = 1994, updatedAt = order)
    ).forEach { events.save(d.newId(), it) }
  }

  private fun books(d: DataAccess, day: LocalDate) {
    val books = d.collection(BooksPlugin.BOOKS, Book.serializer())
    listOf(
      Book("Дюна", "Фрэнк Герберт", BookStatus.READING, "Фантастика", 704, started = day.at(-12)),
      Book("Мастер и Маргарита", "Михаил Булгаков", BookStatus.DONE, "Классика", 480, 5, day.at(-60), day.at(-31)),
      Book("Думай медленно… решай быстро", "Даниэль Канеман", BookStatus.DONE, "Психология", 656, 4, day.at(-110), day.at(-70)),
      Book("Чистый код", "Роберт Мартин", BookStatus.NOT_STARTED, "Программирование", 464),
      Book("Пикник на обочине", "Аркадий и Борис Стругацкие", BookStatus.NOT_STARTED, "Фантастика", 256)
    ).forEach { books.save(d.newId(), it) }
  }

  private fun watching(d: DataAccess, day: LocalDate) {
    val titles = d.collection(WatchingPlugin.TITLES, Title.serializer())
    listOf(
      Title("Фрирен, провожающая в последний путь", MediaKind.ANIME, WatchStatus.WATCHING, 2023, "Фэнтези", episodes = 28, watched = 17, started = day.at(-20)),
      Title("Интерстеллар", MediaKind.MOVIE, WatchStatus.WATCHED, 2014, "Фантастика", rating = 5, started = day.at(-40), finished = day.at(-40)),
      Title("Разделение", MediaKind.SERIES, WatchStatus.PLANNED, 2022, "Триллер", episodes = 19),
      Title("Стальной алхимик: Братство", MediaKind.ANIME, WatchStatus.WATCHED, 2009, "Приключения", episodes = 64, watched = 64, rating = 5)
    ).forEach { titles.save(d.newId(), it) }
  }

  private fun finance(d: DataAccess, day: LocalDate) {
    val accounts = d.collection(FinancePlugin.ACCOUNTS, Account.serializer())
    accounts.save(d.newId(), Account("Накопительный счёт", "Банк", 50000.0, goal = 300000.0, rate = 16.0, opened = day.at(-200)))
    accounts.save(d.newId(), Account("Подушка безопасности", "Банк", 120000.0, goal = 200000.0, opened = day.at(-400)))
    val operations = d.collection(FinancePlugin.OPERATIONS, Operation.serializer())
    val expenses = listOf("Продукты" to 2400.0, "Кафе" to 900.0, "Транспорт" to 350.0, "Продукты" to 1700.0, "Развлечения" to 1500.0, "Здоровье" to 1200.0)
    for (back in 0..40 step 2) {
      val (category, amount) = expenses[(back / 2) % expenses.size]
      operations.save(d.newId(), Operation(OperationKind.EXPENSE, amount + back * 13, category, date = day.at(-back)))
    }
    operations.save(d.newId(), Operation(OperationKind.INCOME, 120000.0, "Зарплата", date = day.at(-5), comment = "Аванс и зарплата"))
    operations.save(d.newId(), Operation(OperationKind.INCOME, 115000.0, "Зарплата", date = day.at(-35)))
    operations.save(d.newId(), Operation(OperationKind.DEPOSIT, 20000.0, account = "Накопительный счёт", date = day.at(-4)))
    d.collection(FinancePlugin.BUDGETS, CategoryBudget.serializer()).apply {
      save(d.newId(), CategoryBudget("Продукты", 25000.0))
      save(d.newId(), CategoryBudget("Кафе", 8000.0))
    }
    d.collection(FinancePlugin.RECURRING, RecurringOperation.serializer()).save(
      d.newId(),
      RecurringOperation(Operation(OperationKind.EXPENSE, 650.0, "Подписки", comment = "Музыка"), day.at(6), anchorDay = day.plusDays(6).day)
    )
  }

  private fun languages(d: DataAccess, day: LocalDate) {
    val lessons = d.collection(LanguagesPlugin.LESSONS, Lesson.serializer())
    lessons.save(d.newId(), Lesson(title = "Урок 1. Знакомство", date = day.at(-14), body = "Ich heiße… / Wie heißt du?"))
    lessons.save(d.newId(), Lesson(title = "Урок 2. В кафе", date = day.at(-7), body = "Ich möchte einen Kaffee, bitte."))
    val words = d.collection(LanguagesPlugin.WORDS, Word.serializer())
    listOf(
      "der Hund" to "собака", "die Katze" to "кошка", "das Buch" to "книга", "lernen" to "учить",
      "schnell" to "быстрый", "die Rechnung" to "счёт", "trinken" to "пить", "heute" to "сегодня"
    ).forEach { (word, translation) -> words.save(d.newId(), Word(word = word, translation = translation)) }
  }

  private fun recipes(d: DataAccess) {
    val recipes = d.collection(RecipesPlugin.RECIPES, Recipe.serializer())
    listOf(
      Recipe("Сырники", RecipeCategory.BREAKFAST.wire, 25, "2", favorite = true, tags = listOf("быстро"),
        body = "## Ингредиенты\n- Творог 5% — 400 г\n- Яйцо — 1 шт.\n- Мука — 3 ст. л.\n- Сахар — 1 ст. л.\n\n## Приготовление\n1. Смешать творог, яйцо и сахар.\n2. Добавить муку, сформировать сырники.\n3. Обжарить по 3 минуты с каждой стороны."),
      Recipe("Овощной суп", RecipeCategory.SOUP.wire, 45, "4", tags = listOf("постное"),
        body = "## Ингредиенты\n- Картофель — 3 шт.\n- Морковь — 1 шт.\n- Лук — 1 шт.\n- Кабачок — 1 шт.\n- Зелень\n\n## Приготовление\n1. Нарезать овощи.\n2. Варить 30 минут, в конце добавить зелень."),
      Recipe("Паста с курицей и шпинатом", RecipeCategory.MAIN.wire, 30, "3", tags = listOf("паста"),
        body = "## Ингредиенты\n- Паста — 250 г\n- Куриное филе — 300 г\n- Шпинат — 100 г\n- Сливки 20% — 200 мл\n\n## Приготовление\n1. Отварить пасту.\n2. Обжарить курицу, добавить шпинат и сливки.\n3. Смешать с пастой."),
      Recipe("Гречка с грибами", RecipeCategory.SIDE.wire, 30, "4", tags = listOf("постное"),
        body = "## Ингредиенты\n- Гречка — 200 г\n- Шампиньоны — 250 г\n- Лук — 1 шт.\n\n## Приготовление\n1. Отварить гречку.\n2. Обжарить лук с грибами.\n3. Смешать и прогреть 2 минуты."),
      Recipe("Греческий салат", RecipeCategory.SALAD.wire, 15, "2", favorite = true, tags = listOf("быстро"),
        body = "## Ингредиенты\n- Огурец — 1 шт.\n- Помидоры — 2 шт.\n- Перец болгарский — 1 шт.\n- Фета — 100 г\n- Маслины — 10 шт.\n- Оливковое масло — 2 ст. л.\n\n## Приготовление\n1. Крупно нарезать овощи.\n2. Добавить фету и маслины, заправить маслом."),
      Recipe("Брускетта с томатами", RecipeCategory.SNACK.wire, 15, "4", tags = listOf("быстро"),
        body = "## Ингредиенты\n- Багет — 1 шт.\n- Помидоры — 3 шт.\n- Чеснок — 1 зубчик\n- Базилик\n\n## Приготовление\n1. Подсушить ломтики багета, натереть чесноком.\n2. Выложить нарезанные томаты с базиликом."),
      Recipe("Банановый хлеб", RecipeCategory.BAKING.wire, 70, "8",
        body = "## Ингредиенты\n- Бананы спелые — 3 шт.\n- Яйца — 2 шт.\n- Мука — 200 г\n- Сахар — 80 г\n- Сливочное масло — 80 г\n- Разрыхлитель — 1 ч. л.\n\n## Приготовление\n1. Размять бананы, смешать с яйцами, сахаром и маслом.\n2. Добавить муку с разрыхлителем.\n3. Выпекать 55 минут при 180 °C."),
      Recipe("Панна-котта", RecipeCategory.DESSERT.wire, 20, "4", tags = listOf("на праздник"),
        body = "## Ингредиенты\n- Сливки 33% — 500 мл\n- Сахар — 60 г\n- Желатин — 10 г\n- Ягоды для соуса — 150 г\n\n## Приготовление\n1. Замочить желатин.\n2. Нагреть сливки с сахаром, растворить желатин.\n3. Разлить по формам и убрать в холодильник на 4 часа."),
      Recipe("Имбирный чай с лимоном", RecipeCategory.DRINK.wire, 10, "2", tags = listOf("быстро"),
        body = "## Ингредиенты\n- Имбирь — 3 см\n- Лимон — ½ шт.\n- Мёд — 2 ч. л.\n- Вода — 500 мл\n\n## Приготовление\n1. Залить нарезанный имбирь кипятком на 7 минут.\n2. Добавить лимон и мёд."),
      Recipe("Соус песто", RecipeCategory.SAUCE.wire, 10, "4",
        body = "## Ингредиенты\n- Базилик — 50 г\n- Пармезан — 50 г\n- Кедровые орехи — 30 г\n- Чеснок — 1 зубчик\n- Оливковое масло — 100 мл\n\n## Приготовление\n1. Измельчить всё в блендере, добавляя масло постепенно.\n2. Посолить по вкусу."),
    ).forEach { recipes.save(d.newId(), it) }
  }


  private fun study(d: DataAccess, day: LocalDate) {
    val subjects = d.collection(StudyPlugin.SUBJECTS, Subject.serializer())
    val math = "Математический анализ"
    val db = "Базы данных"
    subjects.save(d.newId(), Subject(math, 5, "Экзамен", "Иванов И. И.", "3", 36, 36))
    subjects.save(d.newId(), Subject(db, 4, "Зачёт", "Петрова А. С.", "3", 18, 18, 18))
    val tasks = d.collection(StudyPlugin.TASKS, StudyTask.serializer())
    tasks.save(d.newId(), StudyTask("Типовой расчёт №2", math, "ДЗ", day.at(4), StudyTaskStatus.DOING))
    tasks.save(d.newId(), StudyTask("Лабораторная работа 3", db, "Лабораторная", day.at(9)))
    tasks.save(d.newId(), StudyTask("Лабораторная работа 2", db, "Лабораторная", day.at(-6), StudyTaskStatus.SUBMITTED, "5"))
    tasks.save(d.newId(), StudyTask("Коллоквиум", math, "Контрольная", day.at(16)))
  }

  private fun projects(d: DataAccess, day: LocalDate) {
    val projects = d.collection(ProjectsPlugin.PROJECTS, Project.serializer())
    val tasks = d.collection(ProjectsPlugin.TASKS, ProjectTask.serializer())
    val milestones = d.collection(ProjectsPlugin.MILESTONES, Milestone.serializer())
    val app = d.newId()
    projects.save(app, Project("Мобильное приложение", ProjectStatus.IN_PROGRESS, "Личный трекер привычек и задач",
      listOf("Kotlin", "Compose"), created = day.at(-50), started = day.at(-45), tags = listOf("pet"), deadline = day.at(40), tasksMigrated = true))
    val beta = d.newId().also { milestones.save(it, Milestone(app, "Бета-версия", day.at(14), order = 0)) }
    milestones.save(d.newId(), Milestone(app, "Прототип", day.at(-10), done = true, order = 1, completed = day.at(-11)))
    listOf(
      ProjectTask(app, "Экран настроек", ProjectTaskStatus.DOING, TaskPriority.HIGH, day.at(3), beta, order = 0, created = day.at(-8)),
      ProjectTask(app, "Синхронизация", ProjectTaskStatus.TODO, TaskPriority.HIGH, day.at(10), beta, order = 1, created = day.at(-8)),
      ProjectTask(app, "Иконки", ProjectTaskStatus.TODO, TaskPriority.LOW, order = 2, created = day.at(-6)),
      ProjectTask(app, "Онбординг", ProjectTaskStatus.DONE, order = 3, created = day.at(-20), completed = day.at(-2)),
      ProjectTask(app, "Исправить падение на старте", ProjectTaskStatus.TODO, TaskPriority.HIGH, day.at(-1), order = 4, created = day.at(-4))
    ).forEach { tasks.save(d.newId(), it) }
    projects.save(d.newId(), Project("Блог о путешествиях", ProjectStatus.IDEA, "Собрать заметки из поездок", created = day.at(-30), tasksMigrated = true))
    projects.save(d.newId(), Project("Ремонт балкона", ProjectStatus.PAUSED, created = day.at(-90), started = day.at(-80), tasksMigrated = true))
    projects.save(d.newId(), Project("Портфолио", ProjectStatus.READY, created = day.at(-150), started = day.at(-140), finished = day.at(-100), tasksMigrated = true))
  }

  private fun workouts(d: DataAccess, day: LocalDate) {
    val programs = d.collection(WorkoutsPlugin.PROGRAMS, Program.serializer())
    val created = nowMillis()
    val base = Program(
      "Фулбоди 3×",
      listOf(
        WorkoutDay("День A", listOf(Exercise("Приседания со штангой", 4, "6", percent = 75.0), Exercise("Жим лёжа", 4, "6", percent = 75.0), Exercise("Тяга штанги в наклоне", 3, "10", 50.0))),
        WorkoutDay("День B", listOf(Exercise("Становая тяга", 3, "5", percent = 80.0), Exercise("Жим стоя", 4, "8", 35.0), Exercise("Подтягивания", 3, "8"))),
        WorkoutDay("День C", listOf(Exercise("Фронтальные приседания", 3, "8", 50.0), Exercise("Отжимания на брусьях", 3, "10"), Exercise("Планка", 3, "", durationSeconds = 60, durationPerSet = true)))
      ),
      createdAt = created
    )
    val heavy = Program(
      "Силовой блок",
      listOf(
        WorkoutDay("Низ", listOf(Exercise("Приседания со штангой", 5, "3", percent = 85.0), Exercise("Становая тяга", 3, "3", percent = 85.0))),
        WorkoutDay("Верх", listOf(Exercise("Жим лёжа", 5, "3", percent = 85.0), Exercise("Подтягивания", 4, "5")))
      ),
      createdAt = created + 1
    )
    val baseId = d.newId().also { programs.save(it, base) }
    val heavyId = d.newId().also { programs.save(it, heavy) }
    val start = day.mondayOfWeek().plusDays(-7)
    val cycle = Cycle("Зимний цикл", 6, start.toString(), base.days, Progression(step = 2.5), deloadLast = true, createdAt = created)
      .applyProgram(base, setOf(1, 2, 3), baseId)
      .applyProgram(heavy, setOf(4, 5), heavyId)
    d.collection(WorkoutsPlugin.CYCLES, Cycle.serializer()).save(d.newId(), cycle)
    val logs = d.collection(WorkoutsPlugin.LOGS, WorkoutLog.serializer())
    listOf(-9 to "День A", -7 to "День B", -5 to "День C", -2 to "День A").forEach { (offset, title) ->
      logs.save(d.newId(), WorkoutLog(day.at(offset), "Фулбоди 3× · $title", null, listOf(
        LoggedExercise("Приседания со штангой", List(4) { LoggedSet(80.0, 6, true) }),
        LoggedExercise("Жим лёжа", List(4) { LoggedSet(62.5, 6, true) })
      ), finished = true, createdAt = created + offset))
    }
  }

  private fun nutrition(d: DataAccess, day: LocalDate) {
    val foods = d.collection(NutritionPlugin.FOODS, FoodEntry.serializer())
    for (back in 0..6) {
      val date = day.at(-back)
      foods.save(d.newId(), FoodEntry(date, MEAL_BREAKFAST, "Овсяная каша", grams = 250.0, kcal100 = 88.0, protein100 = 3.2, fat100 = 1.8, carbs100 = 15.0))
      if (back == 0)
        continue
      foods.save(d.newId(), FoodEntry(date, MEAL_LUNCH, "Гречка с курицей", grams = 350.0, kcal100 = 140.0, protein100 = 12.0, fat100 = 3.5, carbs100 = 15.0))
      foods.save(d.newId(), FoodEntry(date, MEAL_SNACK, "Яблоко", grams = 180.0, kcal100 = 47.0, protein100 = 0.4, fat100 = 0.4, carbs100 = 9.8))
      foods.save(d.newId(), FoodEntry(date, MEAL_DINNER, "Творог 5%", grams = 200.0, kcal100 = 121.0, protein100 = 17.0, fat100 = 5.0, carbs100 = 1.8))
    }
    val weights = d.collection(NutritionPlugin.WEIGHTS, WeightEntry.serializer())
    for (back in 0..42 step 3) weights.save(day.at(-back), WeightEntry(day.at(-back), 78.4 - (42 - back) * 0.03 + (back % 2) * 0.2))
    val water = d.collection(NutritionPlugin.WATER, WaterDay.serializer())
    for (back in 0..6) water.save(day.at(-back), WaterDay(day.at(-back), if (back == 0) 750 else 1500 + back * 150))
  }

  private fun health(d: DataAccess, day: LocalDate) {
    val created = nowMillis()
    val medications = d.collection(HealthPlugin.MEDICATIONS, Medication.serializer())
    val vitaminD = d.newId().also { medications.save(it, Medication("Витамин D3", MedicationKind.SUPPLEMENT, "2000 МЕ", listOf("09:00"), start = day.at(-30), createdAt = created)) }
    val magnesium = d.newId().also { medications.save(it, Medication("Магний B6", MedicationKind.SUPPLEMENT, "1 таб.", listOf("09:00", "21:00"), start = day.at(-10), createdAt = created)) }
    val intakes = d.collection(HealthPlugin.INTAKES, Intake.serializer())
    for (back in 1..7) {
      val date = day.at(-back)
      listOf(vitaminD to "09:00", magnesium to "09:00", magnesium to "21:00").forEach { (medication, time) ->
        val status = if (back == 3 && time == "21:00") IntakeStatus.SKIPPED else IntakeStatus.TAKEN
        intakes.save(intakeId(medication, date, time), Intake(medication, date, time, status, created))
      }
    }
    val vitals = d.collection(HealthPlugin.VITALS, VitalEntry.serializer())
    for (back in 0..12 step 2) {
      vitals.save(d.newId(), VitalEntry(VitalType.BLOOD_PRESSURE, day.at(-back), "08:30", 118.0 + back % 5, 76.0 + back % 3, createdAt = created))
      vitals.save(d.newId(), VitalEntry(VitalType.PULSE, day.at(-back), "08:30", 64.0 + back % 7, createdAt = created))
    }
    val wellbeing = d.collection(HealthPlugin.WELLBEING, WellbeingDay.serializer())
    val sleep = d.collection(HealthPlugin.SLEEP, SleepEntry.serializer())
    val activity = d.collection(HealthPlugin.ACTIVITY, ActivityDay.serializer())
    for (back in 1..14) {
      val date = day.at(-back)
      wellbeing.save(date, WellbeingDay(date, 3 + back % 3, 3 + (back + 1) % 3, 2 + back % 4))
      sleep.save(date, SleepEntry(date, if (back % 3 == 0) "00:40" else "23:20", if (back % 2 == 0) "07:30" else "07:00", 3 + back % 3))
      activity.save(date, ActivityDay(date, 5200L + back * 410 % 6000, manualSteps = true))
    }
  }
}
