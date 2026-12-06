package org.mobachess

import org.mobachess.session.account.AccountSession
import org.mobachess.session.account.openSecureSessionStore
import org.mobachess.transport.platform.PlatformAccountApi
import java.nio.file.Path
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Проверка с настоящим WinCred и локальным HTTPS. Каждая фаза запускает новый JVM. */
object AccountRestartSmoke {
    @JvmStatic
    fun main(args: Array<String>) {
        if (args.isEmpty()) {
            val runId = UUID.randomUUID().toString()
            try {
                for (phase in listOf("register", "restore", "signed-out")) runPhase(phase, runId)
                println("ACCOUNT_RESTART_SMOKE_PASSED: Windows credential store, three processes, restore and logout")
            } finally {
                openSecureSessionStore(scope(runId))?.use { it.clear() }
            }
            return
        }

        val (phase, runId) = args
        UUID.fromString(runId)
        val username = "restart_" + runId.replace("-", "").take(20)
        val endpoint = System.getProperty("mobachess.backendUrl", "https://localhost:8443")
        val storeScope = scope(runId)
        AccountSession(PlatformAccountApi(endpoint), { it() }, Instant::now, storeFactory = {
            checkNotNull(openSecureSessionStore(storeScope)) { "Тестовое хранилище Windows недоступно" }
        }).use { account ->
            when (phase) {
                "register" -> {
                    check(account.restore().join() == null)
                    check(account.register(username, UUID.randomUUID().toString(), true).join().username == username)
                    check(account.pendingRecoveryKey != null)
                    account.acknowledgeRecoveryKey()
                    check(account.state.storageWarning == null)
                    check(openSecureSessionStore(storeScope) == null)
                }
                "restore" -> {
                    check(account.restore().join()?.username == username)
                    check(account.profile().join().username == username)
                    check(account.state.storageWarning == null)
                    account.logout().join()
                }
                "signed-out" -> check(account.restore().join() == null)
                else -> error("Неизвестный этап проверки")
            }
        }
    }

    private fun scope(runId: String) = "https://restart-$runId.invalid"

    private fun runPhase(phase: String, runId: String) {
        val java = Path.of(System.getProperty("java.home"), "bin", "java.exe")
        val command = mutableListOf(java.toString())
        for (name in listOf("mobachess.backendUrl", "javax.net.ssl.trustStore", "javax.net.ssl.trustStorePassword")) {
            System.getProperty(name)?.let { command.add("-D$name=$it") }
        }
        command.addAll(listOf("-cp", System.getProperty("java.class.path"), AccountRestartSmoke::class.java.name, phase, runId))
        val process = ProcessBuilder(command).inheritIO().start()
        try {
            check(process.waitFor(90, TimeUnit.SECONDS) && process.exitValue() == 0) { "Не прошёл этап $phase" }
        } finally {
            if (process.isAlive) process.destroyForcibly().waitFor()
        }
    }
}
