package org.mobachess.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.Screen
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import org.mobachess.auth.AccountScreen
import org.mobachess.screen.MainMenuScreen
import org.mobachess.screen.SimpleScreen
import org.mobachess.transport.platform.AccountTokens
import org.mobachess.transport.platform.PlatformAccountApi
import org.mobachess.transport.platform.PlatformFailure
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CompletableFuture

/** Первая часть графической проверки: регистрация, перевыпуск ключа, сброс и вход новым паролем. */
internal class AccountRecoveryUiFlow(backendUrl: String, private val captureSessions: () -> Unit) : AutoCloseable {
    private enum class Step {
        START, REGISTER, FIRST_KEY, ACK_FIRST, OPEN_PROFILE, OPEN_SESSIONS, SELECT_PEER,
        CANCEL_REVOKE, SELECT_AGAIN, CONFIRM_REVOKE, CHECK_REVOKED, OPEN_ROTATE, ROTATE, NEW_KEY,
        OPEN_ALL, SELECT_ALL, CONFIRM_ALL, OPEN_RESET, RESET, RESET_KEY, LOGIN, DONE
    }

    private val suffix = UUID.randomUUID().toString().replace("-", "").take(15)
    val username = "ui_a_$suffix"
    val secondUsername = "ui_b_$suffix"
    val secondPassword = secret()
    private val initialPassword = secret()
    private val otherDevice = PlatformAccountApi(backendUrl)
    private lateinit var otherLogin: CompletableFuture<AccountTokens>
    private lateinit var denied: CompletableFuture<Unit>
    private val newPassword = secret()
    private var key = ""
    private var step = Step.START
    val waitingFor: String get() = step.name
    private var frames = 0

    fun advance(current: Screen?): Boolean {
        if (step == Step.DONE) return signedIn(current)
        if (++frames < 3 || current !is SimpleScreen) return false
        when (step) {
            Step.START -> {
                if (current !is AccountScreen) return false
                click(current, "account-toggle")
                next(Step.REGISTER)
            }
            Step.REGISTER -> {
                credentials(current, initialPassword)
                click(current, "account-submit")
                next(Step.FIRST_KEY)
            }
            Step.FIRST_KEY -> {
                key = issued(current) ?: return false
                Gdx.input.inputProcessor.keyDown(Input.Keys.ESCAPE)
                next(Step.ACK_FIRST)
            }
            Step.ACK_FIRST -> {
                check(issued(current) == key && actor(current, "back") == null)
                click(current, "account-ack-key")
                next(Step.OPEN_PROFILE)
            }
            Step.OPEN_PROFILE -> {
                if (current is MainMenuScreen) click(current, "account")
                else if (actor(current, "account-rotate") == null) return false
                otherLogin = otherDevice.login(username, initialPassword)
                next(Step.OPEN_SESSIONS)
            }
            Step.OPEN_SESSIONS -> {
                if (!otherLogin.isDone) return false
                otherLogin.join()
                click(current, "account-sessions")
                next(Step.SELECT_PEER)
            }
            Step.SELECT_PEER, Step.SELECT_AGAIN -> {
                val id = otherLogin.join().identity.sessionId
                if (actor(current, "sessions-revoke-$id") == null) return false
                check(actor(current, "sessions-current") != null)
                val title = current.stage.root.findActor<Label>("sessions-device-$id")
                check(title.text.isNotBlank() && title.text.toString() != "Устройство не указано")
                if (step == Step.SELECT_PEER) captureSessions()
                click(current, "sessions-revoke-$id")
                next(if (step == Step.SELECT_PEER) Step.CANCEL_REVOKE else Step.CONFIRM_REVOKE)
            }
            Step.CANCEL_REVOKE -> {
                click(current, "sessions-cancel")
                next(Step.SELECT_AGAIN)
            }
            Step.CONFIRM_REVOKE -> {
                click(current, "sessions-confirm")
                next(Step.CHECK_REVOKED)
            }
            Step.CHECK_REVOKED -> {
                val id = otherLogin.join().identity.sessionId
                if (actor(current, "sessions-current") == null || actor(current, "sessions-revoke-$id") != null) return false
                denied = verifyOtherDeviceLostAccess()
                Gdx.input.inputProcessor.keyDown(Input.Keys.ESCAPE)
                next(Step.OPEN_ROTATE)
            }
            Step.OPEN_ROTATE -> {
                if (!denied.isDone) return false
                denied.join()
                click(current, "account-rotate")
                next(Step.ROTATE)
            }
            Step.ROTATE -> {
                password(current).text = initialPassword
                click(current, "account-submit")
                next(Step.NEW_KEY)
            }
            Step.NEW_KEY -> {
                val rotated = issued(current) ?: return false
                check(rotated != key)
                key = rotated
                click(current, "account-ack-key")
                otherLogin = otherDevice.login(username, initialPassword)
                next(Step.OPEN_ALL)
            }
            Step.OPEN_ALL -> {
                if (!otherLogin.isDone) return false
                otherLogin.join()
                click(current, "account-sessions")
                next(Step.SELECT_ALL)
            }
            Step.SELECT_ALL -> {
                if (actor(current, "sessions-revoke-${otherLogin.join().identity.sessionId}") == null) return false
                click(current, "sessions-revoke-all")
                next(Step.CONFIRM_ALL)
            }
            Step.CONFIRM_ALL -> {
                click(current, "sessions-confirm")
                next(Step.OPEN_RESET)
            }
            Step.OPEN_RESET -> {
                if (actor(current, "account-forgot") == null) return false
                denied = verifyOtherDeviceLostAccess()
                click(current, "account-forgot")
                next(Step.RESET)
            }
            Step.RESET -> {
                if (!denied.isDone) return false
                denied.join()
                current.stage.root.findActor<TextField>("account-username").text = username
                current.stage.root.findActor<TextField>("account-recovery-key").apply {
                    check(isPasswordMode)
                    text = key
                }
                password(current).text = newPassword
                click(current, "account-submit")
                next(Step.RESET_KEY)
            }
            Step.RESET_KEY -> {
                val rotated = issued(current) ?: return false
                check(rotated != key)
                key = ""
                click(current, "account-ack-key")
                next(Step.LOGIN)
            }
            Step.LOGIN -> {
                credentials(current, newPassword)
                click(current, "account-submit")
                next(Step.DONE)
            }
            Step.DONE -> return true
        }
        return false
    }

    private fun signedIn(screen: Screen?): Boolean = step == Step.DONE &&
        (screen is MainMenuScreen || screen is AccountScreen && actor(screen, "account-rotate") != null)

    private fun credentials(screen: SimpleScreen, secret: String) {
        screen.stage.root.findActor<TextField>("account-username").text = username
        screen.stage.root.findActor<CheckBox>("account-remember").isChecked = false
        password(screen).text = secret
    }

    private fun password(screen: SimpleScreen): TextField =
        screen.stage.root.findActor<TextField>("account-password").also { check(it.isPasswordMode) }

    private fun issued(screen: SimpleScreen): String? =
        screen.stage.root.findActor<Label>("account-issued-key")?.text?.toString()?.also {
            check(it.matches(Regex("[A-Za-z0-9_-]{43}"))) { "Invalid recovery key format" }
        }

    private fun actor(screen: SimpleScreen, id: String): Actor? = screen.stage.root.findActor(id)

    private fun click(screen: SimpleScreen, id: String) {
        check(screen.clickSmokeControl(id)) { "Missing or disabled account control $id at $step" }
    }

    private fun next(next: Step) {
        step = next
        frames = 0
    }

    private fun verifyOtherDeviceLostAccess(): CompletableFuture<Unit> {
        val tokens = otherLogin.join()
        fun denied(request: CompletableFuture<*>) = request.handle { _, failure ->
            check(failure != null && (PlatformAccountApi.failure(failure) as? PlatformFailure)?.status == 401) {
                "Revoked session still has access or the verification request failed"
            }
        }
        return CompletableFuture.allOf(denied(otherDevice.profile(tokens.accessToken)),
            denied(otherDevice.refresh(tokens.refreshToken))).thenApply { Unit }
    }

    override fun close() = otherDevice.close()

    private fun secret() = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(24).also { SecureRandom().nextBytes(it) })
}
