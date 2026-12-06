package org.mobachess.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.Screen
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import org.mobachess.auth.AccountScreen
import org.mobachess.screen.FriendsScreen
import org.mobachess.screen.MainMenuScreen
import org.mobachess.screen.SimpleScreen
import org.mobachess.session.account.AccountSession
import java.util.concurrent.CompletableFuture

internal fun SimpleScreen.clickSmokeControl(id: String): Boolean {
    val widget = stage.root.findActor<Actor>(id) ?: return false
    if (widget is Button && widget.isDisabled || widget.width <= 0f || widget.height <= 0f) return false
    val point = widget.localToStageCoordinates(Vector2(widget.width / 2f, widget.height / 2f))
    viewport.project(point)
    val x = point.x.toInt()
    val y = Gdx.graphics.height - point.y.toInt()
    Gdx.input.inputProcessor.touchDown(x, y, 0, Input.Buttons.LEFT)
    Gdx.input.inputProcessor.touchUp(x, y, 0, Input.Buttons.LEFT)
    return true
}

/** Игрок за экраном общается со вторым реальным аккаунтом на платформе. */
internal class FriendsUiFlow(
    private val first: AccountSession,
    private val second: AccountSession,
    private val capture: (String) -> Unit
) {
    private enum class Step {
        OPEN, ADD, ACCEPT_FRIEND, LIST, OFFLINE, AWAY, ONLINE, INVITE, ACCEPT_MATCH,
        BACK_TO_MENU, NOTIFICATION, JOIN, RETURN, REMOVE, CONFIRM_REMOVE, VERIFY_REMOVE, FINISHED
    }

    private var step = Step.OPEN
    val waitingFor get() = step.name
    private var frames = 0
    private var operation = CompletableFuture.completedFuture(Unit)
    private lateinit var inviteId: String

    fun join(screen: Screen?): String? {
        if (screen !is SimpleScreen || ++frames < 3 || !operation.isDone) return null
        operation.join()
        val peer = requireNotNull(second.identity)
        when (step) {
            Step.OPEN -> {
                val id = if (screen is AccountScreen) "account-friends" else "friends"
                if (screen.clickSmokeControl(id)) next(Step.ADD)
            }
            Step.ADD -> {
                if (screen !is FriendsScreen) return null
                screen.stage.root.findActor<TextField>("friend-username").text = peer.username
                if (screen.clickSmokeControl("friend-add")) next(Step.ACCEPT_FRIEND)
            }
            Step.ACCEPT_FRIEND -> {
                if (status(screen) != "Заявка отправлена игроку ${peer.username}.") return null
                val player = requireNotNull(first.identity).playerId
                operation = second.social().thenCompose { snapshot ->
                    val request = snapshot.friendRequests.single { it.direction == "incoming" && it.playerId == player }
                    second.acceptFriend(request.id)
                }
                next(Step.LIST)
            }
            Step.LIST -> {
                screen.clickSmokeControl("friends-list")
                screen.clickSmokeControl("friends-refresh")
                next(Step.OFFLINE)
            }
            Step.OFFLINE -> {
                if (presence(screen) != "Оффлайн") return null
                operation = second.presence("away")
                next(Step.AWAY)
            }
            Step.AWAY -> {
                if (presence(screen) != "Отошёл") return null
                operation = second.presence("online")
                next(Step.ONLINE)
            }
            Step.ONLINE -> {
                if (presence(screen) != "Онлайн") return null
                capture("friends")
                next(Step.INVITE)
            }
            Step.INVITE -> {
                if (screen.clickSmokeControl("friend-invite-${peer.playerId}")) next(Step.ACCEPT_MATCH)
            }
            Step.ACCEPT_MATCH -> {
                if (status(screen) != "Приглашение отправлено.") return null
                val player = requireNotNull(first.identity).playerId
                operation = second.social().thenCompose { snapshot ->
                    val invite = snapshot.matchInvites.single { it.direction == "incoming" && it.playerId == player && it.status == "pending" }
                    second.acceptInvite(invite.id).thenApply { invite.id }
                }.thenAccept { inviteId = it }.thenApply { Unit }
                next(Step.BACK_TO_MENU)
            }
            Step.BACK_TO_MENU -> {
                // Проверяем доставку уведомлений, пока владелец не на экране друзей.
                if (screen is AccountScreen) {
                    screen.clickSmokeControl("back")
                } else if (screen is FriendsScreen) {
                    screen.clickSmokeControl("back")
                } else if (screen is MainMenuScreen) next(Step.NOTIFICATION)
            }
            Step.NOTIFICATION -> {
                val menu = screen as? MainMenuScreen ?: return null
                val message = menu.stage.root.findActor<Label>("menu-profile-status").text.toString()
                if (message.contains("Матч с ${peer.username} готов") && menu.clickSmokeControl("friends")) next(Step.JOIN)
            }
            Step.JOIN -> {
                if (screen !is FriendsScreen) return null
                if (screen.stage.root.findActor<Actor>("match-join-$inviteId") == null) return null
                capture("invites")
                if (screen.clickSmokeControl("match-join-$inviteId")) {
                    next(Step.RETURN)
                    return inviteId
                }
            }
            else -> error("Unexpected invite test phase $step")
        }
        return null
    }

    fun remove(screen: Screen?): Boolean {
        if (screen !is FriendsScreen || ++frames < 3 || !operation.isDone) return false
        operation.join()
        val peer = requireNotNull(second.identity)
        when (step) {
            Step.RETURN -> { if (screen.clickSmokeControl("friends-list")) next(Step.REMOVE) }
            Step.REMOVE -> { if (screen.clickSmokeControl("friend-remove-${peer.playerId}")) next(Step.CONFIRM_REMOVE) }
            Step.CONFIRM_REMOVE -> { if (screen.clickSmokeControl("friend-confirm-remove")) next(Step.VERIFY_REMOVE) }
            Step.VERIFY_REMOVE -> {
                if (status(screen) != "Игрок удалён из друзей." || presence(screen) != null) return false
                val player = requireNotNull(first.identity).playerId
                operation = second.social().thenApply { snapshot -> check(snapshot.friends.none { it.playerId == player }) }
                next(Step.FINISHED)
            }
            Step.FINISHED -> return true
            else -> error("Unexpected removal test phase $step")
        }
        return false
    }

    private fun status(screen: SimpleScreen) = screen.stage.root.findActor<Label>("friends-status")?.text?.toString()
    private fun presence(screen: SimpleScreen) = screen.stage.root.findActor<Label>("friend-status-${second.identity?.playerId}")?.text?.toString()
    private fun next(target: Step) { step = target; frames = 0 }
}
