package org.mobachess.screen

import org.mobachess.assets.GameAssets
import org.mobachess.assets.MenuArt
import org.mobachess.presentation.HeroCatalog
import org.mobachess.render.MenuBoardPreviewRenderer
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.TextButton

class MainMenuScreen(assets: GameAssets, navigation: ScreenNavigation, catalog: HeroCatalog,
                     private val friendsFeed: FriendsFeed? = null) : SimpleScreen(assets, navigation) {
    private val preview = MenuBoardPreviewRenderer(assets)
    private val profile = label("", true).apply { name = "menu-profile-status" }

    init {
        val actions = mapOf<String, () -> Unit>("play" to navigation::play, "heroes" to navigation::heroes,
            "sandbox" to navigation::sandbox, "settings" to navigation::settings, "about" to {})
        MenuArt.buttons.entries.forEachIndexed { index, (id, path) ->
            stage.addActor(MenuImageButton(assets.uiSprite(path), actions.getValue(id)) { entered -> preview.hover(id, entered) }.apply {
                name = id
                setBounds(80f, 760f - index * 96f, 320f, 66f)
            })
        }
        root.top().right()
        val accountPanel = Table().apply { background = this@MainMenuScreen.background("17212B") }
        accountPanel.pad(18f)
        profile.setWrap(true)
        accountPanel.add(profile).width(300f).padBottom(10f).row()
        if (navigation.onlineConfigured) {
            accountPanel.add(button("Аккаунт", "account", navigation::account)).width(300f).height(44f).padBottom(8f).row()
            accountPanel.add(button("Друзья", "friends", navigation::friends)).width(300f).height(44f).padBottom(8f).row()
            accountPanel.add(button("История и статистика", "history", navigation::history)).width(300f).height(44f).row()
        }
        accountPanel.add(button("Локальная партия", "local-play", navigation::localMatch)).width(300f).height(44f).padTop(8f)
        root.add(accountPanel).top().right()
    }

    override fun update(delta: Float) {
        preview.update(delta)
        friendsFeed?.update()
        val summary = when {
            navigation.restoringAccount -> "Проверяем сохранённый вход…"
            navigation.accountName != null -> "Игрок: ${navigation.accountName}"
            navigation.onlineConfigured -> "Онлайн • войдите в аккаунт"
            else -> "Локальная игра"
        }
        val notice = navigation.accountNotice?.takeUnless { navigation.restoringAccount }
        val social = friendsFeed?.snapshot
        val invite = social?.matchInvites?.firstOrNull { it.status == "accepted" || it.direction == "incoming" }
        val requestCount = social?.friendRequests?.count { it.direction == "incoming" } ?: 0
        val friendsNotice = when {
            invite?.status == "accepted" -> "Матч с ${invite.username} готов"
            invite != null -> "${invite.username} приглашает в матч"
            requestCount > 0 -> "Заявки в друзья: $requestCount"
            else -> null
        }
        profile.setText(listOfNotNull(summary, notice, friendsNotice).joinToString("\n"))
        if (navigation.onlineConfigured) {
            stage.root.findActor<TextButton>("account").isDisabled = navigation.restoringAccount
            stage.root.findActor<TextButton>("friends").isDisabled = navigation.accountName == null
            stage.root.findActor<TextButton>("history").isDisabled = navigation.restoringAccount
            stage.root.findActor<MenuImageButton>("play").touchable =
                if (navigation.restoringAccount) Touchable.disabled else Touchable.enabled
        }
    }

    override fun dispose() { preview.dispose(); super.dispose() }

    override fun drawBackground() {
        batch.draw(assets.texture(MenuArt.BACKGROUND), 0f, 0f, 1600f, 900f)
        preview.draw(batch)
    }
}
