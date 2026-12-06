package org.mobachess.screen

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import org.mobachess.assets.setUiFontScale
import org.mobachess.assets.GameAssets
import org.mobachess.session.account.AccountSession
import org.mobachess.transport.platform.FriendRequest
import org.mobachess.transport.platform.MatchInvite
import org.mobachess.transport.platform.PlatformAccountApi
import org.mobachess.transport.platform.PlatformFailure
import org.mobachess.transport.platform.SocialFriend
import org.mobachess.transport.platform.SocialSnapshot
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.CompletableFuture

class FriendsScreen(
    assets: GameAssets,
    navigation: ScreenNavigation,
    private val account: AccountSession,
    private val feed: FriendsFeed,
    private val fromProfile: Boolean,
) : SimpleScreen(assets, navigation) {
    private enum class Tab(val title: String, val id: String) {
        FRIENDS("Друзья", "friends-list"),
        REQUESTS("Заявки", "friends-requests"),
        INVITES("Приглашения в матч", "friends-invites")
    }

    private val owner = account.identity?.sessionId
    private val body = Table().top()
    private val pager = Table()
    private val tabs = mutableMapOf<Tab, TextButton>()
    private val status = label("", true).apply { name = "friends-status"; setWrap(true) }
    private val username: TextField
    private val clock = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
    private var tab = Tab.FRIENDS
    private var page = 0
    private var rendered: SocialSnapshot? = null
    private var removeTarget: SocialFriend? = null
    private var notice = ""
    private var busy = false
    private var waitForList = false
    private var requestedName: String? = null
    private var leaving = false
    private var disposed = false

    init {
        feed.update()
        if (!fromProfile) {
            val snapshot = feed.snapshot
            tab = when {
                snapshot?.matchInvites?.any { it.status == "accepted" || it.direction == "incoming" } == true -> Tab.INVITES
                snapshot?.friendRequests?.any { it.direction == "incoming" } == true -> Tab.REQUESTS
                else -> Tab.FRIENDS
            }
        }
        installTextFieldStyle()
        val header = Table()
        header.add(label("Друзья").apply { color = gold; setUiFontScale(1.3f) }).left().expandX()
        header.add(button(if (fromProfile) "В профиль" else "В меню", "back", ::back)).width(180f).height(46f)
        root.add(header).growX().padBottom(18f).row()

        username = TextField("", skin).apply {
            name = "friend-username"
            messageText = "Имя игрока"
            maxLength = 32
            setTextFieldListener { _, character -> if (character == '\n' || character == '\r') addFriend() }
        }
        val search = Table().left()
        search.add(username).width(460f).height(50f).padRight(12f)
        search.add(button("Добавить в друзья", "friend-add", ::addFriend)).width(260f).height(50f)
        root.add(search).growX().padBottom(20f).row()
        val sections = Table().left()
        Tab.entries.forEach { section ->
            val control = button(section.title, section.id) {
                if (!busy) {
                    tab = section
                    page = 0
                    removeTarget = null
                    notice = ""
                    showRows()
                }
            }
            tabs[section] = control
            sections.add(control).width(if (section == Tab.INVITES) 295f else 185f).height(48f).padRight(8f)
        }
        sections.add().expandX()
        sections.add(button("Обновить", "friends-refresh") { notice = ""; feed.refresh() }).width(160f).height(46f)
        root.add(sections).growX().padBottom(15f).row()
        root.add(body).grow().row()
        root.add(pager).growX().row()
        root.add(status).growX().minHeight(38f).row()
        showRows()
    }

    private fun addFriend() {
        if (blocked()) return
        val name = username.text.trim()
        if (!Regex("[A-Za-z0-9_]{3,32}").matches(name)) {
            notice = "Введите имя игрока из 3–32 латинских букв, цифр или знака _."
            return
        }
        mutate({ account.addFriend(name) }, "Заявка отправлена игроку $name.", Tab.REQUESTS) {
            username.text = ""
            requestedName = name
        }
    }

    private fun showRows() {
        val snapshot = feed.snapshot
        rendered = snapshot
        body.clearChildren()
        pager.clearChildren()
        tabs.forEach { (section, button) ->
            val count = when (section) {
                Tab.FRIENDS -> snapshot?.friends?.size
                Tab.REQUESTS -> snapshot?.friendRequests?.size
                Tab.INVITES -> snapshot?.matchInvites?.size
            }
            button.setText(if (count != null && count > 0) "${section.title} ($count)" else section.title)
            button.isChecked = section == tab
        }
        val target = removeTarget
        if (target != null && snapshot?.friends?.any { it.playerId == target.playerId } == true) {
            showRemoval(target)
            return
        }
        removeTarget = null
        if (snapshot == null) return

        val count = when (tab) {
            Tab.FRIENDS -> snapshot.friends.size
            Tab.REQUESTS -> snapshot.friendRequests.size
            Tab.INVITES -> snapshot.matchInvites.size
        }
        if (count == 0) {
            val empty = when (tab) {
                Tab.FRIENDS -> "Пока нет друзей. Введите имя игрока, чтобы отправить заявку."
                Tab.REQUESTS -> "Нет заявок в друзья."
                Tab.INVITES -> "Нет приглашений в матч."
            }
            body.add(label(empty).apply { color = muted }).padTop(36f)
            return
        }
        val pages = (count - 1) / PAGE_SIZE + 1
        page = page.coerceIn(0, pages - 1)
        for (index in page * PAGE_SIZE until minOf((page + 1) * PAGE_SIZE, count)) {
            val row = when (tab) {
                Tab.FRIENDS -> friendRow(snapshot.friends[index], snapshot.matchInvites)
                Tab.REQUESTS -> requestRow(snapshot.friendRequests[index])
                Tab.INVITES -> inviteRow(snapshot.matchInvites[index])
            }
            body.add(row).growX().height(78f).padBottom(8f).row()
        }
        if (pages > 1) {
            pager.add(button("Назад", "friends-prev") { page--; showRows() }.apply { isDisabled = page == 0 }).size(140f, 42f)
            pager.add(label("${page + 1} / $pages", true)).pad(0f, 20f, 0f, 20f)
            pager.add(button("Далее", "friends-next") { page++; showRows() }.apply { isDisabled = page == pages - 1 }).size(140f, 42f)
        }
    }

    private fun row(name: String): Table = Table().apply {
        background = this@FriendsScreen.background("202B35")
        pad(9f, 18f, 9f, 16f)
        add(label(name).apply { setEllipsis(true) }).left().width(560f)
    }

    private fun Table.action(text: String, id: String, width: Float = 175f, work: () -> Unit) {
        add(button(text, id) { if (!blocked()) work() }.apply { isDisabled = busy || waitForList })
            .width(width).height(46f).padLeft(8f)
    }

    private fun friendRow(friend: SocialFriend, invites: List<MatchInvite>): Table = row(friend.username).apply {
        val (text, tint) = when (friend.status) {
            "online" -> "Онлайн" to "9AD4A5"
            "away" -> "Отошёл" to "E5C88B"
            else -> "Оффлайн" to "ABB2B5"
        }
        add(label(text, true).apply {
            name = "friend-status-${friend.playerId}"; color = Color.valueOf(tint)
        }).left().expandX()
        val invite = invites.firstOrNull { it.playerId == friend.playerId }
        if (invite == null) {
            action("Пригласить в матч", "friend-invite-${friend.playerId}", 255f) {
                mutate({ account.inviteFriend(friend.playerId) }, "Приглашение отправлено.", Tab.INVITES)
            }
        } else {
            action("Открыть приглашение", "friend-view-invite-${friend.playerId}", 255f) {
                tab = Tab.INVITES
                page = invites.indexOf(invite) / PAGE_SIZE
                showRows()
            }
        }
        action("Удалить", "friend-remove-${friend.playerId}") {
            removeTarget = friend; notice = ""; showRows()
        }
    }

    private fun showRemoval(friend: SocialFriend) {
        val box = Table().apply { background = this@FriendsScreen.background("202B35"); pad(28f) }
        box.add(label("Удалить ${friend.username} из друзей?")).colspan(2).padBottom(18f).row()
        box.action("Удалить", "friend-confirm-remove") {
            mutate({ account.removeFriend(friend.playerId) }, "Игрок удалён из друзей.", Tab.FRIENDS)
        }
        box.action("Отмена", "friend-cancel-remove") { removeTarget = null; showRows() }
        body.add(box).padTop(24f)
    }

    private fun requestRow(request: FriendRequest): Table = row(request.username).apply {
        val incoming = request.direction == "incoming"
        add(label(if (incoming) "Хочет добавить вас в друзья" else "Ожидаем ответа", true)).left().expandX()
        if (incoming) action("Принять", "friend-accept-${request.id}") {
            mutate({ account.acceptFriend(request.id) }, "${request.username} теперь у вас в друзьях.", Tab.FRIENDS)
        }
        action(if (incoming) "Отклонить" else "Отменить", "friend-dismiss-${request.id}") {
            mutate({ account.cancelFriendRequest(request.id) }, if (incoming) "Заявка отклонена." else "Заявка отменена.", Tab.REQUESTS)
        }
    }

    private fun inviteRow(invite: MatchInvite): Table = row(invite.username).apply {
        val incoming = invite.direction == "incoming"
        val accepted = invite.status == "accepted"
        val title = when {
            accepted -> "Приглашение принято"
            incoming -> "Приглашает вас сыграть"
            else -> "Ожидаем ответа"
        }
        add(label("$title • до ${clock.format(invite.expiresAt)}", true)).left().expandX()
        if (accepted) {
            action("Войти в матч", "match-join-${invite.id}", 215f) {
                leaving = true
                navigation.invitedMatch(invite.id)
            }
        } else {
            if (incoming) action("Принять", "match-accept-${invite.id}") {
                mutate({ account.acceptInvite(invite.id) }, "Приглашение принято. Можно войти в матч.", Tab.INVITES)
            }
        }
        val decline = incoming && !accepted
        action(if (decline) "Отклонить" else "Отменить", "match-dismiss-${invite.id}") {
            mutate({ account.cancelInvite(invite.id) }, if (decline) "Приглашение отклонено." else "Приглашение отменено.", Tab.INVITES)
        }
    }

    private fun mutate(call: () -> CompletableFuture<Unit>, message: String, show: Tab, onSuccess: () -> Unit = {}) {
        if (blocked()) return
        busy = true
        notice = ""
        showRows()
        call().whenComplete { _, failure ->
            Gdx.app.postRunnable {
                if (owner == account.identity?.sessionId) feed.refresh()
                if (disposed || leaving || owner != account.identity?.sessionId) return@postRunnable
                busy = false
                waitForList = true
                if (failure == null) {
                    removeTarget = null
                    tab = show
                    page = 0
                    notice = message
                    onSuccess()
                } else {
                    notice = (PlatformAccountApi.failure(failure) as? PlatformFailure)?.message ?: "Не удалось выполнить действие."
                }
                showRows()
            }
        }
    }

    private fun blocked(): Boolean = busy || waitForList || leaving || owner != account.identity?.sessionId

    override fun update(delta: Float) {
        if (leaving) return
        if (owner == null || account.identity?.sessionId != owner) {
            leaving = true
            navigation.account()
            return
        }
        feed.update()
        val refreshCompleted = waitForList && !feed.loading
        if (refreshCompleted) {
            waitForList = false
            // Две встречные заявки сразу создают дружбу.
            requestedName?.let { name ->
                if (feed.snapshot?.friends?.any { it.username.equals(name, ignoreCase = true) } == true) {
                    tab = Tab.FRIENDS
                    page = 0
                    notice = "$name теперь у вас в друзьях."
                }
            }
            requestedName = null
        }
        if (rendered != feed.snapshot || refreshCompleted) showRows()
        username.isDisabled = busy || waitForList
        status.setText(when {
            busy -> "Отправляем запрос…"
            feed.error != null -> listOf(notice, feed.error).filterNot { it.isNullOrBlank() }.joinToString(" ")
            feed.snapshot == null && feed.loading -> "Загружаем друзей…"
            else -> notice
        })
    }

    override fun back() {
        if (leaving) return
        if (removeTarget != null && !busy) {
            removeTarget = null
            showRows()
        } else {
            leaving = true
            if (fromProfile) navigation.account() else navigation.menu()
        }
    }

    override fun dispose() { disposed = true; super.dispose() }

    private companion object { const val PAGE_SIZE = 5 }
}
