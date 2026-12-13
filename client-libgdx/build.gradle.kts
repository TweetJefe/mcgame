plugins { alias(libs.plugins.kotlinMultiplatform) }

kotlin {
    jvm()
    jvmToolchain(21)
    sourceSets {
        jvmMain.dependencies {
            implementation(project(":engine"))
            implementation("net.java.dev.jna:jna:5.18.1")
            implementation("com.badlogicgames.gdx:gdx:1.14.2")
            implementation("com.badlogicgames.gdx:gdx-backend-lwjgl3:1.14.2")
            implementation("com.badlogicgames.gdx:gdx-freetype:1.14.2")
            runtimeOnly("com.badlogicgames.gdx:gdx-platform:1.14.2:natives-desktop")
            runtimeOnly("com.badlogicgames.gdx:gdx-freetype-platform:1.14.2:natives-desktop")
        }
        jvmTest.dependencies { implementation(libs.junit) }
    }
}

tasks.named<Copy>("jvmProcessResources") {
    from(rootProject.file("art")) { into("art"); include("**/*.png", "**/*.jpg", "**/*.ogg", "**/*.mp3") }
    from(rootProject.file("docs/heroes_abilities.txt")) { into("guides") }
}

tasks.register<JavaExec>("run") {
    group = "application"
    description = "Локальный матч Cursed Grid на LibGDX"
    dependsOn("jvmMainClasses")
    mainClass.set("org.mobachess.desktop.DesktopLauncherKt")
    classpath(kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmRuntimeClasspath"])
    workingDir(rootProject.projectDir)
    if (providers.systemProperty("os.name").get().startsWith("Mac", ignoreCase = true)) {
        jvmArgs("-Xdock:name=Cursed Grid", "-Xdock:icon=${rootProject.file("packaging/icons/CursedGrid.icns")}")
    }
    providers.gradleProperty("capture").orNull?.let { systemProperty("mobachess.capture", it) }
    if (providers.gradleProperty("smoke").orNull == "true") systemProperty("mobachess.smoke", "true")
    if (providers.gradleProperty("sandboxSmoke").orNull == "true") systemProperty("mobachess.sandboxSmoke", "true")
    if (providers.gradleProperty("flowSmoke").orNull == "true") systemProperty("mobachess.flowSmoke", "true")
}

tasks.withType<JavaExec>().configureEach {
    providers.gradleProperty("clientConfig").orNull?.let {
        systemProperty("mobachess.clientConfig", rootProject.file(it).absolutePath)
    }
    providers.gradleProperty("playtest").orNull?.let { systemProperty("mobachess.playtest", it) }
    providers.gradleProperty("telegramBotUrl").orNull?.let { systemProperty("mobachess.telegramBotUrl", it) }
    // GLFW на macOS должен работать на первом потоке процесса (AppKit).
    if (providers.systemProperty("os.name").get().startsWith("Mac", ignoreCase = true)) {
        jvmArgs("-XstartOnFirstThread")
    }
    providers.gradleProperty("backendUrl").orNull?.let { systemProperty("mobachess.backendUrl", it) }
    providers.gradleProperty("smokeResult").orNull?.let { systemProperty("mobachess.smokeResult", it) }
    providers.gradleProperty("sandboxUrl").orNull?.let { systemProperty("mobachess.sandboxUrl", it) }
    providers.gradleProperty("serverUrl").orNull?.let { systemProperty("mobachess.serverUrl", it) }
    providers.gradleProperty("ticket").orNull?.let { systemProperty("mobachess.ticket", it) }
    providers.gradleProperty("trustStore").orNull?.let {
        systemProperty("javax.net.ssl.trustStore", it)
        systemProperty("javax.net.ssl.trustStorePassword", "changeit")
    }
}

tasks.register<JavaExec>("accountRestartSmoke") {
    group = "verification"
    description = "Восстановление входа между процессами Windows и удаление сессии при выходе"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.AccountRestartSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
}

tasks.register<JavaExec>("fullAccountSmoke") {
    group = "verification"
    description = "HTTPS-аккаунты, одноразовые билеты, WSS-драфт и подтверждённая история"
    dependsOn("jvmMainClasses")
    mainClass.set("org.mobachess.transport.platform.FullAccountWssSmokeKt")
    classpath(kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmRuntimeClasspath"])
    workingDir(rootProject.projectDir)
}

tasks.register<JavaExec>("accountUiSmoke") {
    group = "verification"
    description = "Отрисовка настоящего экрана входа с маскированным паролем"
    dependsOn("jvmMainClasses")
    mainClass.set("org.mobachess.desktop.DesktopLauncherKt")
    classpath(kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmRuntimeClasspath"])
    workingDir(rootProject.projectDir)
    systemProperty("mobachess.accountUiSmoke", "true")
    systemProperty("mobachess.backendUrl", providers.gradleProperty("backendUrl").getOrElse("https://localhost:8443"))
    systemProperty("mobachess.capture", providers.gradleProperty("accountCapture").getOrElse(layout.buildDirectory.file("reports/account-ui.png").get().asFile.absolutePath))
}

tasks.register<JavaExec>("onlineUiFlowSmoke") {
    group = "verification"
    description = "Скрытая графическая проверка настоящего HTTPS/WSS-драфта, расстановки и истории"
    dependsOn("jvmMainClasses")
    mainClass.set("org.mobachess.desktop.DesktopLauncherKt")
    classpath(kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmRuntimeClasspath"])
    workingDir(rootProject.projectDir)
    systemProperty("mobachess.onlineUiFlowSmoke", "true")
    systemProperty("mobachess.backendUrl", providers.gradleProperty("backendUrl").getOrElse("https://localhost:8443"))
    systemProperty("mobachess.onlineFlowCapture", providers.gradleProperty("onlineFlowCapture").getOrElse(layout.buildDirectory.file("reports/online-ui").get().asFile.absolutePath))
}

tasks.register<JavaExec>("onlineSmoke") {
    group = "verification"
    dependsOn("jvmMainClasses")
    mainClass.set("org.mobachess.transport.game.OnlineWssSmokeKt")
    classpath(kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmRuntimeClasspath"])
}

tasks.withType<JavaExec>().configureEach {
    providers.gradleProperty("onlineUiSmoke").orNull?.let { systemProperty("mobachess.onlineUiSmoke", it) }
    providers.gradleProperty("onlineCapture").orNull?.let { systemProperty("mobachess.onlineCapture", it) }
}

tasks.withType<JavaExec>().configureEach {
    providers.gradleProperty("ebisuUiSmoke").orNull?.let { systemProperty("mobachess.ebisuUiSmoke", it) }
    providers.gradleProperty("ebisuCapture").orNull?.let { systemProperty("mobachess.ebisuCapture", it) }
}

tasks.register<JavaExec>("ebisuSmoke") {
    group = "verification"
    dependsOn("jvmMainClasses")
    mainClass.set("org.mobachess.transport.game.EbisuWssSmokeKt")
    classpath(kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmRuntimeClasspath"])
}


tasks.withType<JavaExec>().configureEach {
    providers.gradleProperty("threeHeroesUiSmoke").orNull?.let { systemProperty("mobachess.threeHeroesUiSmoke", it) }
    providers.gradleProperty("threeHeroesCapture").orNull?.let { systemProperty("mobachess.threeHeroesCapture", it) }
}

tasks.register<JavaExec>("threeHeroesSmoke") {
    group = "verification"
    dependsOn("jvmMainClasses")
    mainClass.set("org.mobachess.transport.game.ThreeHeroesWssSmokeKt")
    classpath(kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmRuntimeClasspath"])
}


tasks.withType<JavaExec>().configureEach {
    providers.gradleProperty("nextThreeHeroesUiSmoke").orNull?.let { systemProperty("mobachess.nextThreeHeroesUiSmoke", it) }
    providers.gradleProperty("nextThreeHeroesCapture").orNull?.let { systemProperty("mobachess.nextThreeHeroesCapture", it) }
}

tasks.register<JavaExec>("nextThreeHeroesSmoke") {
    group = "verification"
    dependsOn("jvmMainClasses")
    mainClass.set("org.mobachess.transport.game.NextThreeHeroesWssSmokeKt")
    classpath(kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmRuntimeClasspath"])
}


tasks.withType<JavaExec>().configureEach {
    providers.gradleProperty("terrainTrioUiSmoke").orNull?.let { systemProperty("mobachess.terrainTrioUiSmoke", it) }
    providers.gradleProperty("terrainTrioCapture").orNull?.let { systemProperty("mobachess.terrainTrioCapture", it) }
}
tasks.register<JavaExec>("terrainTrioSmoke") {
    group = "verification"
    dependsOn("jvmMainClasses")
    mainClass.set("org.mobachess.transport.game.TerrainTrioWssSmokeKt")
    classpath(kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmRuntimeClasspath"])
}

tasks.withType<JavaExec>().configureEach {
    providers.gradleProperty("lifeTrioUiSmoke").orNull?.let { systemProperty("mobachess.lifeTrioUiSmoke", it) }
    providers.gradleProperty("lifeTrioCapture").orNull?.let { systemProperty("mobachess.lifeTrioCapture", it) }
}
tasks.register<JavaExec>("lifeTrioSmoke") {
    group = "verification"
    dependsOn("jvmMainClasses")
    mainClass.set("org.mobachess.transport.game.LifeTrioWssSmokeKt")
    classpath(kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmRuntimeClasspath"])
}

tasks.withType<JavaExec>().configureEach {
    providers.gradleProperty("finalFiveUiSmoke").orNull?.let { systemProperty("mobachess.finalFiveUiSmoke", it) }
    providers.gradleProperty("finalFiveCapture").orNull?.let { systemProperty("mobachess.finalFiveCapture", it) }
}
tasks.register<JavaExec>("finalFiveSmoke") {
    group = "verification"
    dependsOn("jvmMainClasses")
    mainClass.set("org.mobachess.transport.game.FinalFiveWssSmokeKt")
    classpath(kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmRuntimeClasspath"])
}


tasks.register<JavaExec>("draftSmoke") {
    group = "verification"
    dependsOn("jvmMainClasses")
    mainClass.set("org.mobachess.transport.game.DraftWssSmokeKt")
    classpath(kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmRuntimeClasspath"])
}


tasks.register<JavaExec>("recoverySmoke") {
    group = "verification"
    dependsOn("jvmMainClasses")
    mainClass.set("org.mobachess.transport.game.RecoveryWssSmokeKt")
    classpath(kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmRuntimeClasspath"])
    providers.gradleProperty("recoveryDirectory").orNull?.let { systemProperty("mobachess.recoveryDirectory", it) }
    providers.gradleProperty("recoveryTimeoutSeconds").orNull?.let { systemProperty("mobachess.recoveryTimeoutSeconds", it) }
}


// Самостоятельный клиент: только JAR и библиотеки, без серверных ключей и локальных аккаунтов.
tasks.register<Sync>("stagePlaytest") {
    group = "distribution"
    description = "Подготовить клиент и библиотеки для пакета плейтеста"
    dependsOn("jvmJar")
    into(layout.buildDirectory.dir("playtest/lib"))
    from(tasks.named("jvmJar"))
    from(configurations["jvmRuntimeClasspath"])
}

// Проверка шрифтов требует OpenGL и явно запускается отдельно от обычных JVM-тестов.
tasks.register<JavaExec>("fontUiSmoke") {
    group = "verification"
    description = "Скрытая проверка шрифтов на 900p, 1440p и 4K с кадрами до/после"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.FontUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(projectDir)
}


tasks.register<JavaExec>("boxMovementUiSmoke") {
    group = "verification"
    description = "Графическая проверка кликов и перетаскивания коробки в матче и песочнице"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.BoxMovementUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
}


tasks.register<JavaExec>("shivaDispelUiSmoke") {
    group = "verification"
    description = "Графическая проверка развеивания Шивы по серверным снимкам"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.ShivaDispelUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
    providers.gradleProperty("shivaSnapshots").orNull?.let { args(it) }
}


tasks.register<JavaExec>("ginsengRootUiSmoke") {
    group = "verification"
    description = "Графическая проверка поедания корня и готовности ульт"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.GinsengRootUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
    providers.gradleProperty("rootSnapshots").orNull?.let { args(it) }
}


tasks.register<JavaExec>("bolotnikUiSmoke") {
    group = "verification"
    description = "Графическая проверка бросков Болотника по серверным снимкам"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.BolotnikUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
    providers.gradleProperty("bolotnikSnapshots").orNull?.let { args(it) }
}


tasks.register<JavaExec>("brandMenuUiSmoke") {
    group = "verification"
    description = "Главное меню Cursed Grid: отрисовка, кнопки, ввод и состояния аккаунта"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.BrandMenuUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
}

tasks.register<JavaExec>("matchSearchUiSmoke") {
    group = "verification"
    description = "Поиск в Play: настоящая отрисовка, отмена и передача сессии из вторичных экранов"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.MatchSearchUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
}


tasks.register<JavaExec>("abilityHelpUiSmoke") {
    group = "verification"
    description = "Проверка панелей способностей и подсказок в матче без сети"
    dependsOn("jvmTestClasses")
    mainClass.set("org.junit.runner.JUnitCore")
    args("org.mobachess.AbilityHelpUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
    systemProperty("mobachess.abilityHelpUiSmoke", "true")
}

// Оба пользовательских пути справки: каталог и окно героя поверх онлайн-драфта.
tasks.register<JavaExec>("heroDetailsUiSmoke") {
    group = "verification"
    description = "Точная прокрутка справки героя: дробные жесты, остановка, wheel и drag"
    dependsOn("jvmTestClasses")
    mainClass.set("org.junit.runner.JUnitCore")
    args("org.mobachess.OnlineDraftUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
    systemProperty("mobachess.draftUiSmoke", "true")
    systemProperty("mobachess.draftUiCapture", layout.buildDirectory.dir("reports/hero-details-ui").get().asFile.absolutePath)
}

// Снимки и интерактивная проверка авторизации запускаются отдельно от JVM-тестов.
tasks.register<JavaExec>("authMenuUiSmoke") {
    group = "verification"
    description = "Формы авторизации в стиле меню: вкладки, ввод, восстановление и размеры окна"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.auth.AuthMenuUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
}

// Настоящие экраны аккаунта/социальных функций с безопасным подменным транспортом.
tasks.register<JavaExec>("accountSocialMenuUiSmoke") {
    group = "verification"
    description = "Профиль, друзья и история: состояния, действия, прокрутка и размеры окна"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.AccountSocialMenuUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
}

// Ограничения ввода проверяются отдельно от визуальной темы авторизации.
tasks.register<JavaExec>("accountInputUiSmoke") {
    group = "verification"
    description = "ASCII-ввод, атомарная вставка и валидация форм аккаунта в настоящем GL"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.auth.AccountInputUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
}

// Защита конца хода проверяется мышью и клавиатурой на локальном и онлайн-экранах.
tasks.register<JavaExec>("endTurnUiSmoke") {
    group = "verification"
    description = "Графическая проверка блокировки конца хода кнопкой и Enter"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.EndTurnUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
}

// Общая тема: ввод сервера, состояния кнопок, расстановка и подтверждение сессий.
tasks.register<JavaExec>("commonControlsUiSmoke") {
    group = "verification"
    description = "Общие контролы: мышь, Tab/Enter, disabled, драфт и сессии"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.CommonControlsUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
}

// Настройки проверяются настоящими Scene2D-контролами и повторным открытием поверх Stage.
tasks.register<JavaExec>("settingsUiSmoke") {
    group = "verification"
    description = "Настройки: ползунки, клавиатура, сохранение, переиспользуемое окно и размеры"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.SettingsUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
}

// Меню поверх живого матча: ввод, подтверждение, часы и размеры окна без сервера.
tasks.register<JavaExec>("matchMenuUiSmoke") {
    group = "verification"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.MatchMenuUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
}

// Настройки над живым матчем: lifecycle, ввод, часы и события подменного транспорта.
tasks.register<JavaExec>("matchSettingsUiSmoke") {
    group = "verification"
    description = "Настройки без выхода из локального/онлайн-матча и песочницы"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.MatchSettingsUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
}

// Покрытие края измеряется в GL на прозрачном framebuffer отдельно от обычных JVM-тестов.
tasks.register<JavaExec>("uiShapesUiSmoke") {
    group = "verification"
    description = "Сглаживание контуров UI, Retina, tint и восстановление Batch"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.UiShapesUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
}

// Реальные события расстановки проверяются на обоих экранах одним общим view.
tasks.register<JavaExec>("preparationUiSmoke") {
    group = "verification"
    description = "Общая локальная/онлайн-расстановка, перетаскивание и авторитетные снимки"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.PreparationUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
    args(providers.gradleProperty("preparationCapture").getOrElse(layout.buildDirectory.dir("reports/preparation-ui").get().asFile.absolutePath))
}

tasks.register<JavaExec>("sandboxWssSmoke") {
    group = "verification"
    description = "Очистка доски через настоящий Python WSS, клиентскую сессию и Scene2D"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.SandboxWssSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
}

// Контраст и семантика контролов проверяются на настоящих локальном и сетевом редакторах.
tasks.register<JavaExec>("editorControlsUiSmoke") {
    group = "verification"
    dependsOn("jvmTestClasses")
    mainClass.set("org.mobachess.EditorControlsUiSmoke")
    classpath(kotlin.targets["jvm"].compilations["test"].output.allOutputs,
        kotlin.targets["jvm"].compilations["main"].output.allOutputs, configurations["jvmTestRuntimeClasspath"])
    workingDir(rootProject.projectDir)
}
