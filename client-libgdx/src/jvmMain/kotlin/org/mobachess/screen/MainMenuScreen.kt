package org.mobachess.screen

import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.ui.*
import com.badlogic.gdx.utils.Align
import org.mobachess.assets.GameAssets
import org.mobachess.assets.MenuArt
import org.mobachess.assets.MenuFonts
import org.mobachess.presentation.HeroCatalog
import org.mobachess.screen.menu.BrandMenuButton
import org.mobachess.screen.menu.MenuDecoration
import org.mobachess.session.online.MatchSearchController
import org.mobachess.session.online.MatchSearchPhase

class MainMenuScreen(assets: GameAssets, navigation: ScreenNavigation, catalog: HeroCatalog,
                     private val friendsFeed: FriendsFeed? = null,
                     private val matchSearch: MatchSearchController? = null) : SimpleScreen(assets, navigation) {
    private val fonts=MenuFonts()
    private val decoration=MenuDecoration(assets.pixel)
    private val items=mutableListOf<BrandMenuButton>()
    private val profile=Label("",Label.LabelStyle(fonts.body,MenuDecoration.MUTED)).apply {
        name="menu-profile-status"; setEllipsis(true)
    }
    private val heading=Label("Локальная игра",Label.LabelStyle(fonts.heading,MenuDecoration.IVORY)).apply { name="menu-card-title"; setAlignment(Align.left) }
    private val accountButtons=mutableMapOf<String,TextButton>()

    init {
        val actions=listOf("play" to ::play, "heroes" to navigation::heroes,
            "sandbox" to navigation::sandbox, "settings" to navigation::settings, "about" to ::about)
        val labels=listOf("Play","Heroes","Sandbox","Settings","About")
        actions.forEachIndexed { index, (id, action) ->
            val style=TextButton.TextButtonStyle().apply {
                font=fonts.display; fontColor=MenuDecoration.IVORY
                overFontColor=MenuDecoration.CORAL; downFontColor=MenuDecoration.IVORY
                disabledFontColor=MenuDecoration.MUTED
            }
            val item=BrandMenuButton(labels[index],style,decoration,action,
                if (id == "play") Label.LabelStyle(fonts.body, MenuDecoration.MUTED) else null).apply {
                name=id; setBounds(72f,477f-index*82f,417f,70f)
            }
            items.add(item); stage.addActor(item)
        }
        val panel=Table().apply {
            name="menu-account-panel"; background=decoration.panel(); pad(26f,32f,24f,26f)
            setBounds(1162f,if(navigation.onlineConfigured) 651f else 703f,400f,if(navigation.onlineConfigured) 214f else 162f)
        }
        heading.setEllipsis(true)
        panel.add(heading).minWidth(0f).growX().left().height(28f).row()
        panel.add(profile).minWidth(0f).growX().left().height(26f).padBottom(10f).row()
        if(navigation.onlineConfigured) {
            val tools=Table()
            listOf(Triple("Аккаунт","account",navigation::account),
                Triple("Друзья","friends",navigation::friends),
                Triple("История","history",navigation::history)).forEach { (text,id,action) ->
                val tool=control(text,id,action,true)
                accountButtons[id]=tool
                tools.add(tool).minWidth(0f).growX().height(32f).padRight(5f)
            }
            panel.add(tools).growX().height(32f).padBottom(12f).row()
        }
        panel.add(control("Локальная партия","local-play",navigation::localMatch)).growX().height(48f)
        stage.addActor(panel)
        skin.add("default",Window.WindowStyle(fonts.heading,MenuDecoration.IVORY,decoration.panel()))
        stage.addListener(object: InputListener() {
            override fun keyDown(event: InputEvent?, keycode: Int): Boolean {
                val index=items.indexOf(stage.keyboardFocus)
                if(index<0) return false
                when(keycode) {
                    Input.Keys.UP -> stage.keyboardFocus=items[(index+items.size-1)%items.size]
                    Input.Keys.DOWN -> stage.keyboardFocus=items[(index+1)%items.size]
                    Input.Keys.ENTER,Input.Keys.SPACE -> items[index].activate()
                    else -> return false
                }
                return true
            }
        })
    }
    private fun play() {
        val search = matchSearch
        if (search?.state?.active == true) search.cancel() else navigation.play()
    }
    private fun control(text: String, id: String, action: () -> Unit, compact: Boolean=false): TextButton {
        val style=TextButton.TextButtonStyle().apply {
            font=if(compact) fonts.body else fonts.control
            fontColor=MenuDecoration.IVORY; disabledFontColor=MenuDecoration.MUTED
            up=decoration.button(MenuDecoration.BURGUNDY,Color.valueOf("A85B55"))
            over=decoration.button(Color.valueOf("743940"),MenuDecoration.CORAL)
            down=decoration.button(Color.valueOf("38202B"),MenuDecoration.IVORY)
            disabled=decoration.button(MenuDecoration.INK,Color.valueOf("522631"))
        }
        return TextButton(text,style).apply {
            name=id; setProgrammaticChangeEvents(false)
            addListener(object: com.badlogic.gdx.scenes.scene2d.utils.ChangeListener() {
                override fun changed(event: ChangeEvent?, actor: Actor?) { if(!isDisabled) action() }
            })
        }
    }
    private fun about() {
        val dialog=Dialog("Cursed Grid",skin).apply { name="menu-about"; padTop(46f) }
        val text=Label("Онлайн-шахматы с героями мифов и легенд.\n\nВыбирай героев, сочетай способности и предметы.\nКаждый ход имеет цену.",Label.LabelStyle(fonts.body,MenuDecoration.IVORY))
        text.setWrap(true)
        dialog.contentTable.pad(28f).add(text).width(500f)
        val close=control("Назад","about-close", { dialog.hide(); stage.keyboardFocus=items[4] })
        dialog.buttonTable.pad(0f,28f,22f,28f).add(close).width(200f).height(44f)
        dialog.key(Input.Keys.ESCAPE,false)
        dialog.show(stage)
    }
    override fun show() { super.show(); stage.keyboardFocus=items.first() }
    override fun update(delta: Float) {
        friendsFeed?.update()
        val search = matchSearch?.state
        heading.setText(if(navigation.onlineConfigured) navigation.accountName?.let { "Игрок: $it" } ?: "Cursed Grid Online" else "Локальная игра")
        val summary=when {
            navigation.restoringAccount -> "Проверяем сохранённый вход…"
            navigation.onlineConfigured && navigation.accountName == null -> "Войдите, чтобы играть онлайн"
            search?.active == true -> "Поиск соперника продолжается"
            navigation.onlineConfigured -> "Готов к следующему матчу"
            else -> "На одном устройстве"
        }
        val social=friendsFeed?.snapshot
        val invite=social?.matchInvites?.firstOrNull { it.status=="accepted" || it.direction=="incoming" }
        val requests=social?.friendRequests?.count { it.direction=="incoming" } ?: 0
        val notice=when {
            navigation.restoringAccount -> null
            invite?.status=="accepted" -> "Матч с ${invite.username} готов"
            invite!=null -> "${invite.username} приглашает в матч"
            requests>0 -> "Заявки в друзья: $requests"
            else -> navigation.accountNotice
        }
        profile.setText(notice ?: summary)
        accountButtons["account"]?.isDisabled=navigation.restoringAccount
        accountButtons["friends"]?.isDisabled=navigation.accountName==null
        accountButtons["history"]?.isDisabled=navigation.restoringAccount
        items.first().isDisabled=navigation.restoringAccount
        items.first().apply {
            searchActivity = search?.active == true
            matched = search?.phase == MatchSearchPhase.FOUND
            setText(when (search?.phase) {
                MatchSearchPhase.SEARCHING -> "Ищем…"
                MatchSearchPhase.CONNECTING, MatchSearchPhase.RETRYING -> "Поиск…"
                MatchSearchPhase.FAILED -> "Повторить"
                MatchSearchPhase.FOUND -> "Найден!"
                else -> "Play"
            })
            detailText = when (search?.phase) {
                MatchSearchPhase.CONNECTING -> "Подключение · ${search.elapsed} · Отмена"
                MatchSearchPhase.SEARCHING -> "${search.elapsed} · Отмена"
                MatchSearchPhase.RETRYING -> "Связь… · ${search.elapsed} · Отмена"
                MatchSearchPhase.FAILED -> search.notice ?: "Не удалось подключиться"
                MatchSearchPhase.FOUND -> "Переходим к драфту…"
                else -> ""
            }
        }
    }
    override fun drawBackground() {
        batch.draw(assets.texture(MenuArt.BACKGROUND),0f,0f,1600f,900f)
        val logo=assets.uiSprite(MenuArt.LOGO)
        batch.draw(logo,100f,566f,330f,330f*logo.regionHeight/logo.regionWidth)
        decoration.divider(batch,78f,60f,322f,.85f,7f)
    }
    override fun dispose() { super.dispose(); fonts.dispose() }
}
