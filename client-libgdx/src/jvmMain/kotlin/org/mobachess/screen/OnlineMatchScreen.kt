package org.mobachess.screen

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.InputMultiplexer
import com.badlogic.gdx.InputProcessor
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.ImageButton
import com.badlogic.gdx.scenes.scene2d.ui.Stack
import com.badlogic.gdx.scenes.scene2d.ui.Table
import org.mobachess.presentation.animation.EbisuLuckAnimation
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.Scaling
import org.mobachess.assets.MatchHudArt
import model.FigureColor
import model.Position
import org.mobachess.settings.ClientSettings
import org.mobachess.assets.GameAssets
import org.mobachess.match.state.OnlineSide
import org.mobachess.match.state.OnlineSquare
import org.mobachess.render.BoardGeometry
import org.mobachess.session.online.OnlineGameSession

/** Сетевой экран: подтверждённое состояние и независимые временные эффекты. */
class OnlineMatchScreen private constructor(assets: GameAssets, navigation: ScreenNavigation,
    val session: OnlineGameSession, connect: Boolean,
    settings: ClientSettings?) : SimpleScreen(assets, navigation) {
    constructor(assets: GameAssets, navigation: ScreenNavigation, url: String, ticket: String,
                settings: ClientSettings? = null) :
        this(assets, navigation, OnlineGameSession(url, ticket, dispatch = { action -> Gdx.app.postRunnable(action) }), true, settings)
    constructor(assets: GameAssets, navigation: ScreenNavigation, url: String, ticket: String, sandbox: Boolean,
                settings: ClientSettings? = null) :
        this(assets, navigation, OnlineGameSession(url, ticket, dispatch = { action -> Gdx.app.postRunnable(action) }, sandbox = sandbox), true, settings)
    constructor(assets: GameAssets, navigation: ScreenNavigation, session: OnlineGameSession,
                settings: ClientSettings? = null) :
        this(assets, navigation, session, false, settings)
    private var transferred = false
    private val geometry = BoardGeometry()
    private val coordinates = org.mobachess.render.BoardCoordinatesRenderer(assets)
    private val drag = org.mobachess.presentation.OnlineBoardDrag(session,geometry)
    private val castFlashes = org.mobachess.render.CastFlashRenderer()
    private val boardSoundPlayer = org.mobachess.audio.BoardSoundPlayer(settings)
    private val warriorRenderer = org.mobachess.render.PocketWarriorRenderer(assets)
    private val rootConsumptionRenderer = org.mobachess.render.GinsengRootRenderer(assets)
    private val cellHighlights = org.mobachess.render.BoardCellHighlightRenderer(assets)
    private val moveHighlight = Color(.35f,.95f,.64f,.30f)
    private val selectedHighlight = Color(1f,.72f,.18f,.30f)
    private val sightAttackHighlight = Color(1f,.4f,.15f,.30f)
    private val statusLabel = label("Подключение…", true)
    private val turnLabel = label("")
    private val clockReading = MatchClockReading()
    private val opponentLabel = label("", true).apply {
        name = "online-opponent-name"
        setWrap(true)
        setAlignment(Align.center)
    }
    private val kingThreat = KingThreatView(assets)
    private val goldBalance = GoldBalanceView(assets)
    private val abilityPanel = com.badlogic.gdx.scenes.scene2d.ui.Table()
    private var panelKey = ""
    private val finalRenderer = org.mobachess.render.OnlineFinalRenderer(assets)
    private val lifeRenderer = org.mobachess.render.OnlineLifeRenderer(assets)
    private val sightPulseRenderer = org.mobachess.render.PirateSightPulseRenderer(assets)
    private val boardItemsRenderer = org.mobachess.render.OnlineBoardItemsRenderer(assets)
    private val terrainRenderer = org.mobachess.render.OnlineTerrainRenderer(assets)
    private val bountyCoinRenderer = org.mobachess.render.BountyCoinRenderer(assets)
    private val moveRenderer = org.mobachess.render.OnlineMoveRenderer()
    private val abilityRenderer = org.mobachess.render.OnlineAbilityRenderer(assets, settings)

    private val finalFiveSmokeEnabled = System.getProperty("mobachess.finalFiveUiSmoke") == "true"
    private val lifeTrioSmokeEnabled = System.getProperty("mobachess.lifeTrioUiSmoke") == "true"
    private val terrainTrioSmokeEnabled = System.getProperty("mobachess.terrainTrioUiSmoke") == "true"
    private val nextThreeHeroesSmokeEnabled = System.getProperty("mobachess.nextThreeHeroesUiSmoke") == "true"
    private val threeHeroesSmokeEnabled = finalFiveSmokeEnabled || lifeTrioSmokeEnabled || terrainTrioSmokeEnabled || nextThreeHeroesSmokeEnabled || System.getProperty("mobachess.threeHeroesUiSmoke") == "true"
    private var threePendingVersion = -1L
    private var threeElapsed = 0f
    private var threeDebugKey = ""
    private var threeResumed = false
    private var threeResumeCount = 0
    private var threeResumeState: org.mobachess.match.state.ClientGameState? = null
    private val ebisuSmokeEnabled = System.getProperty("mobachess.ebisuUiSmoke") == "true"
    private var ebisuPendingVersion = -1L
    private var ebisuElapsed = 0f
    private val effectCaptures = mutableSetOf<String>()
    private val terrainObservedIds = mutableSetOf<Long>()
    private val smokeEnabled = System.getProperty("mobachess.onlineUiSmoke") == "true"
    private var smokeElapsed = 0f
    private var smokeMoved = false
    private var smokeEnded = false
    private var smokeCaptured = false
    private var smokeSettled = 0f
    private var promotionBody = "QUEEN"
    private val sandboxEditor = if(session.sandbox) org.mobachess.screen.sandbox.OnlineSandboxPanel(session,assets,skin) else null
    private val shop = OnlineShopView(session, assets, skin, ::background, ::button) { dismissShop() }
    private val openShop = shopButton {
        sandboxEditor?.cancelPlacement()
        sandboxEditor?.isVisible = false
        session.selectedPiece?.let(shop::open)
        menuButton.toFront()
    }
    private val menuButton = button("Меню", "online-menu", ::openPauseMenu)
    private val editorButton = button("Редактор", "online-sandbox-editor") {
        shop.close(); sandboxEditor?.open(); menuButton.toFront()
    }
    private val pauseMenu = Table().apply { isVisible = false }
    private val heroHud = OnlineHeroHud(assets, skin, session, ::background)
    private val bag = CaptureBag(assets, geometry, session.losses, retained = { id ->
        session.movements.active.any { move -> move.victims.any { it.id.toLong() == id } } ||
            session.visuals.active.any { it.animatedPiece && it.target.id.toLong() == id }
    }) {
        drag.cancel()
        heroHud.hideHelp()
    }
    private val endTurn = MatchEndTurnButton(assets) {
        if (session.canEndTurn()) { drag.cancel(); session.endTurn() }
    }
    private val resign = button("Сдаться", "online-resign") { session.resign() }
    init {
        abilityRenderer.visibility = session.sightPulses::pieceAlpha
        rootConsumptionRenderer.visibility = session.sightPulses::pieceAlpha
        root.clearChildren()
        root.pad(24f)
        val header = Table()
        val wallet = Table()
        val moneySlot = Image(assets.uiSprite(MatchHudArt.MONEY_SLOT)).apply {
            name = "online-money-slot"
            setScaling(Scaling.fit)
            touchable = Touchable.disabled
        }
        wallet.add(Stack(GoldIncomeCoinView(assets,session.goldIncome), moneySlot, goldBalance)).size(152f, 70f)
        wallet.add(Image(assets.uiSprite(MatchHudArt.GOLD)).apply {
            name = "online-gold-icon"
            setScaling(Scaling.fit)
            touchable = Touchable.disabled
        }).size(80f).padLeft(8f)
        val walletOverlay = Table().apply {
            setFillParent(true)
            touchable = Touchable.childrenOnly
            bottom().right().padRight(24f).padBottom(20f)
            add(wallet)
        }
        val clockOverlay = Table().apply {
            // Свободное место на столе между монетами и кошельком. Центр часов (1350, 450).
            setBounds(1218f, 90f, 264f, 492f)
            touchable = Touchable.childrenOnly
            top()
            add(endTurn).size(264f).row()
            add(turnLabel).padTop(4f).row()
            add(opponentLabel).width(200f).padTop(4f)
        }
        header.add().expandX()
        if(session.sandbox) header.add(editorButton).size(160f,54f).padRight(12f)
        header.add(openShop).size(80f).right()
        root.add(header).growX().row()
        root.add().grow().row()
        statusLabel.setWrap(true)
        val statusOverlay = Table().apply {
            setFillParent(true); touchable = Touchable.childrenOnly
            bottom().left().padLeft(24f).padBottom(24f)
            add(statusLabel).width(290f).minHeight(38f)
        }
        val controlsOverlay = Table().apply {
            setFillParent(true); touchable = Touchable.childrenOnly
            bottom().left().padLeft(24f).padBottom(90f)
            add(abilityPanel).width(270f)
        }

        pauseMenu.name = "online-pause-menu"
        pauseMenu.setFillParent(true)
        pauseMenu.touchable = Touchable.enabled
        pauseMenu.addListener(object : InputListener() {
            override fun touchDown(event: InputEvent?, x: Float, y: Float, pointer: Int, button: Int): Boolean = true
        })
        pauseMenu.background = background("10171CEB")
        val panel = Table()
        panel.add(label("Меню матча")).padBottom(20f).row()
        panel.add(button("Продолжить", "online-pause-close") { pauseMenu.isVisible = false }).width(320f).height(48f).pad(8f).row()
        lateinit var promotionButton: com.badlogic.gdx.scenes.scene2d.ui.TextButton
        promotionButton = button("Превращение: QUEEN") {
            val bodies = listOf("QUEEN", "ROOK", "BISHOP", "KNIGHT")
            promotionBody = bodies[(bodies.indexOf(promotionBody) + 1) % bodies.size]
            promotionButton.setText("Превращение: $promotionBody")
        }
        panel.add(promotionButton).width(320f).height(48f).pad(8f).row()
        if(!session.sandbox) panel.add(resign).width(320f).height(48f).pad(8f).row()
        panel.add(button("Восстановить соединение") { session.connect(); pauseMenu.isVisible = false }).width(320f).height(48f).pad(8f).row()
        panel.add(button("В меню", "online-leave-menu") { leaveMatch() }).width(320f).height(48f).pad(8f)
        pauseMenu.add(panel)
        openShop.isDisabled = true
        stage.addActor(statusOverlay)
        stage.addActor(controlsOverlay)
        stage.addActor(heroHud)
        stage.addActor(clockOverlay)
        stage.addActor(walletOverlay)
        stage.addActor(kingThreat)
        stage.addActor(bag)
        stage.addActor(bag.window)
        stage.addActor(shop)
        sandboxEditor?.let(stage::addActor)
        stage.addActor(menuButton.apply {
            setBounds(24f, 822f, 150f, 54f)
        })
        stage.addActor(pauseMenu)
        if (connect) session.connect()
    }
    override fun show() {
        super.show()
        if (threeHeroesSmokeEnabled) { Gdx.input.inputProcessor = null; return }
        Gdx.input.inputProcessor = OnlineMatchInput(session, EndTurnShortcut(
            blocked = {
                bag.window.isVisible || pauseMenu.isVisible || shop.isVisible || sandboxEditor?.isVisible == true ||
                    sandboxEditor?.placementHint != null ||
                    stage.keyboardFocus is com.badlogic.gdx.scenes.scene2d.ui.TextField ||
                    stage.actors.any { it is com.badlogic.gdx.scenes.scene2d.ui.Window && it.isVisible && it.isModal }
            }, action = { endTurn.activate() }
        ), object : InputAdapter() {
            override fun keyDown(keycode: Int): Boolean {
                if (!pauseMenu.isVisible && !bag.window.isVisible) return false
                if (keycode == Input.Keys.ESCAPE) back()
                return true
            }
            override fun keyUp(keycode: Int) = pauseMenu.isVisible || bag.window.isVisible
            override fun keyTyped(character: Char) = pauseMenu.isVisible || bag.window.isVisible
        }, stage, object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if(pointer!=0 || button!=Input.Buttons.LEFT) return false
                drag.cancel()
                if (session.state?.items?.offer != null || shop.isVisible || pauseMenu.isVisible || sandboxEditor?.isVisible == true) return true
                val point = viewport.unproject(Vector2(screenX.toFloat(), screenY.toFloat()))
                val square = geometry.cell(point.x, point.y) ?: return false
                val destination = OnlineSquare(square.row, square.column)
                val state = session.state ?: return false
                if (sandboxEditor?.place(destination) == true) return true
                if (!session.sightPulses.canTargetSquare(destination)) return true
                if (destination in session.targets) {
                    val selected = state.pieces.firstOrNull { it.id == session.selectedPiece }
                    if (session.destroyingSight) session.destroySight(destination)
                    else if (session.selectedItemSlot != null) session.useSelectedItem(destination)
                    else if (session.selectedAbility != null) session.chooseAbilitySquare(destination)
                    else session.move(destination, if (selected?.body == "PAWN" && destination.row in listOf(0, 7)) promotionBody else null)
                } else {
                    val piece = state.pieces.firstOrNull { it.position == destination }
                    if (piece != null) {
                        val ordinary = session.selectedAbility==null && session.selectedItemSlot==null && !session.destroyingSight
                        session.select(piece.id)
                        if(ordinary) drag.begin(piece,org.mobachess.render.Point(point.x,point.y))
                    } else session.clearSelection()
                }
                return true
            }
            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                if(pointer!=0 || drag.pieceId==null) return false
                val p = viewport.unproject(Vector2(screenX.toFloat(),screenY.toFloat()))
                drag.move(org.mobachess.render.Point(p.x,p.y)); return true
            }
            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if(pointer!=0 || button!=Input.Buttons.LEFT || drag.pieceId==null) return false
                val p = viewport.unproject(Vector2(screenX.toFloat(),screenY.toFloat()))
                val square = geometry.cell(p.x,p.y)?.let { OnlineSquare(it.row,it.column) }
                val piece = session.state?.pieces?.firstOrNull { it.id==drag.pieceId }
                drag.release(org.mobachess.render.Point(p.x,p.y),square,
                    promotionBody.takeIf { piece?.body=="PAWN" && square?.row in listOf(0,7) })
                return true
            }
        }, object : InputAdapter() {
            override fun keyDown(keycode: Int): Boolean {
                if (keycode == Input.Keys.ESCAPE) { back(); return true }
                val slot = when (keycode) { Input.Keys.Q -> 0; Input.Keys.W -> 1; else -> return false }
                if (shop.isVisible || pauseMenu.isVisible || sandboxEditor?.isVisible == true ||
                    sandboxEditor?.placementHint != null) return true
                if (heroHud.activateSkill(slot)) drag.cancel()
                return true
            }
        }, modalOpen = { pauseMenu.isVisible || bag.window.isVisible },
            onDeselect = { drag.cancel(); shop.close(); sandboxEditor?.cancelPlacement() })
    }
    override fun update(delta: Float) {
        if (session.matchPhase == org.mobachess.session.online.OnlineMatchPhase.DRAFT) {
            if (!transferred) { transferred = true; navigation.onlineDraft(session) }
            return
        }
        if (finalFiveSmokeEnabled || terrainTrioSmokeEnabled || lifeTrioSmokeEnabled) terrainObservedIds.addAll(session.visuals.terrainActive.map { it.event.id })
        val readinessCovered = session.rootConsumption.active.map { it.pieceId }.toSet() +
            session.visuals.active.flatMap { listOfNotNull(it.event.actorId,it.target.id) } +
            session.visuals.terrainActive.flatMap { effect ->
                effect.subjects.map { it.id } + effect.resultingSubjects.map { it.id } + listOfNotNull(effect.event.actorId,effect.event.targetId)
            }
        abilityRenderer.updateStatuses(session.state, delta, readinessCovered)
        session.goldIncome.update(delta)
        session.sightPulses.update(delta)
        sightPulseRenderer.update(delta, Gdx.input.isKeyPressed(Input.Keys.ALT_LEFT) || Gdx.input.isKeyPressed(Input.Keys.ALT_RIGHT))
        session.visuals.update(delta)
        if(shop.isVisible || pauseMenu.isVisible || sandboxEditor?.isVisible==true || session.selectedAbility!=null || session.selectedItemSlot!=null || session.destroyingSight) drag.cancel()
        drag.update(delta)
        val landed = session.movements.update(delta)
        session.rootConsumption.update(delta)
        session.warriorSummons.update(delta)
        session.bountyCoins.update(delta,session.movements,session.visuals,session.state)
        terrainRenderer.update(delta)
        session.boardSounds.update(landed, session.movements, session.visuals.busy || session.rootConsumption.active.isNotEmpty())
            .forEach(boardSoundPlayer::play)
        val state = session.state
        kingThreat.refresh(org.mobachess.presentation.KingThreatPresentation.online(state))
        editorButton.isDisabled = state?.items?.offer != null
        if (editorButton.isDisabled) {
            drag.cancel()
            if (shop.isVisible) shop.close()
            sandboxEditor?.cancelPlacement()
            sandboxEditor?.isVisible = false
        }
        shop.refresh()
        sandboxEditor?.refresh()
        val focusedId = (shop.pieceId ?: session.selectedPiece)?.takeIf { session.sightPulses.pieceAlpha(it) > 0f }
        val selected = state?.pieces?.firstOrNull { it.id == focusedId }
        val luck = session.visuals.active.lastOrNull { it.ability == EbisuLuckAnimation.ABILITY }
        heroHud.refresh(focusedId, luck)
        openShop.isDisabled = selected == null || !session.canOpenShop(selected.id) || luck != null
        val halves = state?.let {
            if (it.viewerSide == OnlineSide.WHITE) it.economy.whiteHalves else it.economy.blackHalves
        } ?: 0
        goldBalance.setHalves(halves)
        val nextKey = "${state?.version}:${selected?.id}:${session.connected}:${session.selectedAbility}:${session.selectedBorrowed}:${session.selectedTarget}:${session.selectedItemSlot}:${session.destroyingSight}"
        if (nextKey != panelKey) {
            panelKey = nextKey; abilityPanel.clearChildren()
            if (selected?.side == state?.viewerSide && state?.items?.sights?.any { it.owner != state.viewerSide } == true) {
                val strike = button("Срубить Pirate's Sight", "online-destroy-sight") { session.selectSightAttack() }
                strike.isDisabled = !session.canSelectSightAttack()
                strike.isChecked = session.destroyingSight
                abilityPanel.add(strike).width(270f).height(42f).pad(3f).row()
            }
            if (session.destroyingSight) abilityPanel.add(label("Выберите подсвеченный Sight • расходует ход", true).apply { setWrap(true) }).width(270f).pad(6f).row()
            if (session.selectedTarget != null) abilityPanel.add(label("Выберите клетку назначения", true).apply { setWrap(true) }).width(270f).pad(6f).row()
            if (session.selectedItemSlot != null) abilityPanel.add(label("Выберите подсвеченную клетку для предмета", true).apply { setWrap(true) }).width(270f).pad(6f).row()
            if (session.selectedAbility != null || session.selectedItemSlot != null || session.destroyingSight) abilityPanel.add(button("Обычное перемещение") { selected?.let { session.select(it.id) } }).width(270f).height(42f).row()
        }
        if (finalFiveSmokeEnabled) updateFinalFiveSmoke(delta) else if (lifeTrioSmokeEnabled) updateLifeTrioSmoke(delta) else if (terrainTrioSmokeEnabled) updateTerrainTrioSmoke(delta) else if (threeHeroesSmokeEnabled) updateThreeHeroesSmoke(delta)
        if (ebisuSmokeEnabled) updateEbisuSmoke(delta)
        if (smokeEnabled) updateSmoke(delta)
        val completion = if (state?.outcome?.finished == true && session.storageStatus == null) "Результат ожидает подтверждения платформой" else session.storageStatus
        val matchStatus = if (state?.outcome?.finished == true && state.outcome.reason == "CHECKMATE")
            "Матч завершён: мат" else session.status
        statusLabel.setText(listOfNotNull(sandboxEditor?.placementHint, matchStatus, if(session.sandbox) null else completion).joinToString("\n"))
        val opponent = session.opponentName?.takeUnless { session.sandbox }
        opponentLabel.setText(state?.let {
            if (opponent == null) "Ход ${it.turnNumber}" else "Ход ${it.turnNumber} • Соперник: $opponent"
        } ?: "")
        geometry.flipped = !session.sandbox && state?.viewerSide == OnlineSide.BLACK
        bag.isDisabled = state == null || shop.isVisible || sandboxEditor?.isVisible == true || state.items.offer != null
        if (bag.isDisabled && bag.window.isVisible) bag.window.close()
        bag.refresh(if (session.sandbox) null else state?.viewerSide?.let { model.FigureColor.valueOf(it.name) })
        turnLabel.setText(state?.let {
            when {
                it.outcome.finished -> "Матч завершён"
                !session.connected -> "Нет соединения"
                session.endingTurn -> "Передаём ход…"
                it.activeSide == it.viewerSide -> "Ваш ход"
                else -> "Ход соперника"
            }
        } ?: "Ожидание матча")
        val now = System.nanoTime()
        val live = session.connected && state != null && !state.outcome.finished
        clockReading.sync(state?.clock?.takeUnless { session.sandbox }, now, live)
        endTurn.refresh(
            state?.takeIf { live }?.let { it.activeSide == OnlineSide.WHITE },
            clockReading.nanos(OnlineSide.WHITE, now), clockReading.nanos(OnlineSide.BLACK, now),
            session.canEndTurn(), session.endingTurn
        )
        resign.isDisabled = !session.connected || state == null || state.outcome.finished
    }

    /** Только запуск с явным smoke-свойством: автоматизированный ввод использует серверные Targets. */
    private fun updateSmoke(delta: Float) {
        smokeElapsed += delta
        val state = session.state
        if (state != null && state.activeSide == state.viewerSide && state.turnNumber <= 2 && !state.outcome.finished) {
            if (!state.moveUsed && !smokeMoved) {
                if (session.selectedPiece == null) {
                    state.pieces.firstOrNull { it.side == state.viewerSide && it.body == "PAWN" && it.position.column == 4 }
                        ?.let { session.select(it.id) }
                } else if (session.targets.isNotEmpty()) {
                    session.move(session.targets.last()); smokeMoved = true
                }
            } else if (state.moveUsed && !smokeEnded) {
                session.endTurn(); smokeEnded = true
            }
        }
        if (state != null && state.turnNumber >= 3) smokeSettled += delta
        if (smokeElapsed > 65f && !smokeCaptured) {
            System.err.println("ONLINE_UI_SMOKE_TIMEOUT: ${session.status}; version=${state?.version}")
            captureSmoke(); Gdx.app.exit()
        }
    }
    private fun updateEbisuSmoke(delta: Float) {
        ebisuElapsed += delta
        val state = session.state ?: return
        if (state.turnNumber >= 5) { smokeSettled += delta; return }
        if (ebisuElapsed > 80f) { System.err.println("EBISU_UI_SMOKE_TIMEOUT: ${session.status}; version=${state.version}"); captureSmoke(); Gdx.app.exit(); return }
        if (state.activeSide != state.viewerSide || state.version == ebisuPendingVersion || session.visuals.active.isNotEmpty()) return
        val hero = state.pieces.firstOrNull { it.heroId != null && it.side == state.viewerSide }
        state.items.offer?.let {
            if (session.resolveItemOffer(it.items.first())) ebisuPendingVersion = state.version
            return
        }
        val ability = if (state.viewerSide == OnlineSide.WHITE && !state.abilityUsed) when (state.turnNumber) { 1 -> "HOOK"; 3 -> EbisuLuckAnimation.ABILITY; else -> null } else null
        if (ability != null && hero != null) {
            if (session.selectedPiece != hero.id) { session.select(hero.id); return }
            if (session.selectedAbility != ability) {
                session.selectAbility(ability)
                if (ability == EbisuLuckAnimation.ABILITY) ebisuPendingVersion = state.version
                return
            }
            val target = if (ability == "HOOK") OnlineSquare(3, 5) else OnlineSquare(3, 2)
            if (target in session.targets) { session.cast(target); ebisuPendingVersion = state.version }
            return
        }
        if (!state.moveUsed) {
            val mover = hero ?: state.pieces.firstOrNull { it.side == state.viewerSide && it.body == "KING" } ?: return
            if (session.selectedPiece != mover.id) { session.select(mover.id); return }
            val destination = if (hero != null) OnlineSquare(if (state.turnNumber == 1) 4 else 5, 3)
                else OnlineSquare(if (state.turnNumber == 2) 6 else 7, 7)
            if (destination in session.targets) { session.move(destination); ebisuPendingVersion = state.version }
        } else { session.endTurn(); ebisuPendingVersion = state.version }
    }
    private fun updateThreeHeroesSmoke(delta: Float) {
        threeElapsed += delta
        val state = session.state ?: return
        if (threeElapsed > 110f) { System.err.println("THREE_HEROES_UI_SMOKE_TIMEOUT: ${session.status}; version=${state.version}"); captureSmoke(); Gdx.app.exit(); return }
        val debugKey = "v=${state.version};turn=${state.turnNumber};active=${state.activeSide};abilityUsed=${state.abilityUsed};moveUsed=${state.moveUsed};piece=${session.selectedPiece};ability=${session.selectedAbility};targets=${session.targets};pending=$threePendingVersion;status=${session.status}"
        if (debugKey != threeDebugKey) { threeDebugKey = debugKey; println("THREE_HEROES_UI_PROGRESS: $debugKey") }
        if (nextThreeHeroesSmokeEnabled && state.abilityUsed) {
            org.mobachess.transport.game.NextThreeHeroesDemo.casts[state.turnNumber]?.let {
                org.mobachess.transport.game.NextThreeHeroesDemo.checkCast(state, it.ability)
            }
        }
        if (state.turnNumber >= if (nextThreeHeroesSmokeEnabled) 8 else 9) {
            if (session.visuals.active.isNotEmpty()) return
            check(session.visuals.startedCount == 6) { "Missing native hero effects: ${session.visuals.startedCount}" }
            if (nextThreeHeroesSmokeEnabled) org.mobachess.transport.game.NextThreeHeroesDemo.checkFinal(state) else {
            check(state.economy.whiteHalves == 3 && state.economy.blackHalves == 17 && state.economy.marks.isEmpty()) { "Unexpected final economy: ${state.economy}" }
            check(state.pieces.none { it.id in setOf(5, 6, 8) }) { "Missing revenge capture" }
            }
            if (!threeResumed) {
                threeResumed = true; threeResumeCount = session.visuals.startedCount; threeResumeState = state; session.connect(); return
            }
            if (session.connected && state !== threeResumeState) {
                check(state.pieces == threeResumeState?.pieces && state.lightning == threeResumeState?.lightning &&
                    state.events == threeResumeState?.events && state.economy == threeResumeState?.economy) { "Reconnect changed confirmed state" }
                check(threeResumeCount == session.visuals.startedCount) { "Reconnect replayed an animation" }
                smokeSettled += delta
            }
            return
        }
        if (!session.connected || state.activeSide != state.viewerSide || state.version == threePendingVersion || session.visuals.active.isNotEmpty()) return
        val cast = (if (nextThreeHeroesSmokeEnabled) org.mobachess.transport.game.NextThreeHeroesDemo.casts else org.mobachess.transport.game.ThreeHeroesDemo.casts)[state.turnNumber]
        if (cast != null && !state.abilityUsed) {
            if (session.selectedPiece != cast.piece) { session.select(cast.piece); return }
            if (session.selectedAbility != cast.ability) {
                // NONE casts immediately without a target query.
                if (cast.target == null) threePendingVersion = state.version
                session.selectAbility(cast.ability); return
            }
            if (cast.target != null && cast.target in session.targets) { session.cast(cast.target); threePendingVersion = state.version }
            return
        }
        if (!state.moveUsed) {
            val move = (if (nextThreeHeroesSmokeEnabled) org.mobachess.transport.game.NextThreeHeroesDemo.moves else org.mobachess.transport.game.ThreeHeroesDemo.moves)[state.turnNumber] ?: return
            if (session.selectedPiece != move.piece) { session.select(move.piece); return }
            if (move.target in session.targets) { session.move(move.target); threePendingVersion = state.version }
        } else { session.endTurn(); threePendingVersion = state.version }
    }
    private fun updateTerrainTrioSmoke(delta: Float) {
        threeElapsed += delta
        val state = session.state ?: return
        if (threeElapsed > 150f) { System.err.println("TERRAIN_TRIO_UI_SMOKE_TIMEOUT: ${session.status}; version=${state.version}"); captureSmoke(); Gdx.app.exit(); return }
        org.mobachess.transport.game.TerrainTrioDemo.checkProjection(state)
        if (state.abilityUsed && state.activeSide == state.viewerSide) {
            org.mobachess.transport.game.TerrainTrioDemo.casts[state.turnNumber]?.let {
                org.mobachess.transport.game.TerrainTrioDemo.checkCast(state, it.ability)
            }
        }
        if (state.turnNumber == 9) {
            if (session.visuals.busy) return
            org.mobachess.transport.game.TerrainTrioDemo.checkFinal(state)
            val abilities = org.mobachess.transport.game.TerrainTrioDemo.casts.values.map { it.ability }.toSet()
            val reactions = setOf("legacy.mine_trigger", "legacy.bog_capture", "legacy.blast_capture", "legacy.blast_death")
            val expected = state.events.filter { it.abilityId in abilities || it.effectType in reactions }.map { it.id }.toSet()
            check(terrainObservedIds == expected && session.visuals.startedCount == expected.size) { "Missing/extra native terrain effects: $terrainObservedIds versus $expected" }
            if (!threeResumed) {
                threeResumed = true; threeResumeCount = session.visuals.startedCount; threeResumeState = state; session.connect(); return
            }
            if (session.connected && state !== threeResumeState) {
                check(state.pieces == threeResumeState?.pieces && state.terrain == threeResumeState?.terrain && state.events == threeResumeState?.events)
                check(threeResumeCount == session.visuals.startedCount)
                smokeSettled += delta
            }
            return
        }
        if (!session.connected || state.activeSide != state.viewerSide || state.version == threePendingVersion || session.visuals.busy) return
        val cast = org.mobachess.transport.game.TerrainTrioDemo.casts[state.turnNumber]
        if (cast != null && !state.abilityUsed) {
            if (session.selectedPiece != cast.piece) { session.select(cast.piece); return }
            if (session.selectedAbility != cast.ability) {
                if (cast.target == null) threePendingVersion = state.version
                session.selectAbility(cast.ability); return
            }
            if (cast.target != null && cast.target in session.targets) { session.cast(cast.target); threePendingVersion = state.version }
            return
        }
        if (!state.moveUsed) {
            val move = org.mobachess.transport.game.TerrainTrioDemo.moves[state.turnNumber] ?: return
            if (session.selectedPiece != move.piece) { session.select(move.piece); return }
            if (move.target in session.targets) { session.move(move.target); threePendingVersion = state.version }
        } else { session.endTurn(); threePendingVersion = state.version }
    }
    private fun updateLifeTrioSmoke(delta: Float) {
        threeElapsed += delta
        val state = session.state ?: return
        if (threeElapsed > 190f) { System.err.println("LIFE_TRIO_UI_SMOKE_TIMEOUT: ${session.status}; version=${state.version}"); captureSmoke(); Gdx.app.exit(); return }
        org.mobachess.transport.game.LifeTrioDemo.checkProjection(state)
        if (state.abilityUsed && state.activeSide == state.viewerSide) {
            org.mobachess.transport.game.LifeTrioDemo.casts[state.turnNumber]?.let {
                org.mobachess.transport.game.LifeTrioDemo.checkCast(state, it.ability)
            }
        }
        if (state.turnNumber == 12) {
            if (session.visuals.busy) return
            org.mobachess.transport.game.LifeTrioDemo.checkFinal(state)
            val abilities = org.mobachess.transport.game.LifeTrioDemo.casts.values.map { it.ability }.toSet()
            val reactions = org.mobachess.presentation.animation.OnlineLifeEvents.effects
            val expected = state.events.filter { it.abilityId in abilities || it.effectType in reactions }.map { it.id }.toSet()
            check(terrainObservedIds == expected && session.visuals.startedCount == expected.size) { "Missing/extra native terrain effects: $terrainObservedIds versus $expected" }
            if (!threeResumed) {
                threeResumed = true; threeResumeCount = session.visuals.startedCount; threeResumeState = state; session.connect(); return
            }
            if (session.connected && state !== threeResumeState) {
                check(state.pieces == threeResumeState?.pieces && state.terrain == threeResumeState?.terrain && state.life == threeResumeState?.life && state.events == threeResumeState?.events)
                check(threeResumeCount == session.visuals.startedCount)
                smokeSettled += delta
            }
            return
        }
        if (!session.connected || state.activeSide != state.viewerSide || state.version == threePendingVersion || session.visuals.busy) return
        val cast = org.mobachess.transport.game.LifeTrioDemo.casts[state.turnNumber]
        if (cast != null && !state.abilityUsed && (state.turnNumber != 9 || state.moveUsed)) {
            if (session.selectedPiece != cast.piece) { session.select(cast.piece); return }
            if (session.selectedAbility != cast.ability) {
                if (cast.target == null) threePendingVersion = state.version
                session.selectAbility(cast.ability); return
            }
            if (cast.target != null && cast.target in session.targets) { session.cast(cast.target); threePendingVersion = state.version }
            return
        }
        if (!state.moveUsed) {
            val move = org.mobachess.transport.game.LifeTrioDemo.moves[state.turnNumber] ?: return
            if (session.selectedPiece != move.piece) { session.select(move.piece); return }
            if (move.target in session.targets) { session.move(move.target); threePendingVersion = state.version }
        } else { session.endTurn(); threePendingVersion = state.version }
    }
    private fun updateFinalFiveSmoke(delta: Float) {
        threeElapsed += delta
        val state = session.state ?: return
        if (threeElapsed > 240f) { System.err.println("FINAL_FIVE_UI_SMOKE_TIMEOUT: ${session.status}; version=${state.version}; turn=${state.turnNumber}; targets=${session.targets}"); captureSmoke(); Gdx.app.exit(); return }
        org.mobachess.transport.game.FinalFiveDemo.checkProjection(state)
        if (state.turnNumber == 15) {
            if (session.visuals.busy) return
            org.mobachess.transport.game.FinalFiveDemo.checkFinal(state)
            val expected = org.mobachess.transport.game.FinalFiveDemo.expectedVisualIds(state)
            check(terrainObservedIds == expected && session.visuals.startedCount == expected.size) { "Missing/extra final hero effects: $terrainObservedIds versus $expected" }
            if (!threeResumed) { threeResumed = true; threeResumeCount = session.visuals.startedCount; threeResumeState = state; session.connect(); return }
            if (session.connected && state !== threeResumeState) {
                check(state.pieces == threeResumeState?.pieces && state.final == threeResumeState?.final && state.events == threeResumeState?.events)
                check(threeResumeCount == session.visuals.startedCount)
                smokeSettled += delta
            }
            return
        }
        if (!session.connected || state.activeSide != state.viewerSide || state.version == threePendingVersion || session.visuals.busy) return
        val cast = org.mobachess.transport.game.FinalFiveDemo.casts[state.turnNumber]
        if (cast != null && !state.abilityUsed && (state.turnNumber != 9 || state.moveUsed)) {
            if (session.selectedPiece != cast.piece) { session.select(cast.piece); return }
            if (session.selectedAbility != cast.ability || session.selectedBorrowed != cast.borrowed) {
                if (cast.target == null) threePendingVersion = state.version
                session.selectAbility(cast.ability, cast.borrowed); return
            }
            val square = if (session.selectedTarget == null) cast.target else cast.destination
            if (square != null && square in session.targets) {
                val completes = cast.destination == null || session.selectedTarget != null
                if (completes) threePendingVersion = state.version
                session.chooseAbilitySquare(square)
            }
            return
        }
        if (!state.moveUsed) {
            val move = org.mobachess.transport.game.FinalFiveDemo.moves[state.turnNumber] ?: return
            if (session.selectedPiece != move.piece) { session.select(move.piece); return }
            if (move.target in session.targets) { session.move(move.target); threePendingVersion = state.version }
        } else { session.endTurn(); threePendingVersion = state.version }
    }
    override fun render(delta: Float) {
        super.render(delta)
        if (threeHeroesSmokeEnabled) {
            if (finalFiveSmokeEnabled || terrainTrioSmokeEnabled || lifeTrioSmokeEnabled) session.visuals.terrainActive.filter { it.age >= .35f }.forEach { effect ->
                val name = effect.ability.lowercase() + if (effect.event.borrowed) ".borrowed" else ""
                if (effectCaptures.add(name)) System.getProperty(if (finalFiveSmokeEnabled) "mobachess.finalFiveCapture" else if (lifeTrioSmokeEnabled) "mobachess.lifeTrioCapture" else "mobachess.terrainTrioCapture")?.let { saveFrame("$it.$name.png") }
            }
            session.visuals.active.filter { it.age >= .35f }.forEach { effect ->
                val name = effect.ability.lowercase() + if (effect.event.borrowed) ".borrowed" else ""
                if (effectCaptures.add(name)) System.getProperty(if (finalFiveSmokeEnabled) "mobachess.finalFiveCapture" else if (lifeTrioSmokeEnabled) "mobachess.lifeTrioCapture" else if (terrainTrioSmokeEnabled) "mobachess.terrainTrioCapture" else if (nextThreeHeroesSmokeEnabled) "mobachess.nextThreeHeroesCapture" else "mobachess.threeHeroesCapture")?.let { saveFrame("$it.$name.png") }
            }
            if (!smokeCaptured && smokeSettled >= 1f) { captureSmoke(); Gdx.app.exit() }
        }
        if (ebisuSmokeEnabled) {
            session.visuals.active.filter { it.age >= .35f }.forEach { effect ->
                val name = if (effect.hook) "hook" else "luck"
                if (effectCaptures.add(name)) System.getProperty("mobachess.ebisuCapture")?.let { saveFrame("$it.$name.png") }
            }
            if (!smokeCaptured && smokeSettled >= 1f) { captureSmoke(); Gdx.app.exit() }
        }
        if (smokeEnabled && !smokeCaptured && smokeSettled >= 1f) {
            captureSmoke(); Gdx.app.exit()
        }
    }
    private fun captureSmoke() {
        val path = System.getProperty(if (finalFiveSmokeEnabled) "mobachess.finalFiveCapture" else if (lifeTrioSmokeEnabled) "mobachess.lifeTrioCapture" else if (terrainTrioSmokeEnabled) "mobachess.terrainTrioCapture" else if (nextThreeHeroesSmokeEnabled) "mobachess.nextThreeHeroesCapture" else if (threeHeroesSmokeEnabled) "mobachess.threeHeroesCapture" else if (ebisuSmokeEnabled) "mobachess.ebisuCapture" else "mobachess.onlineCapture") ?: return
        val state = session.state
        saveFrame(path); smokeCaptured = true
        val board = state?.pieces?.sortedBy { it.id }?.joinToString("\n") { "${it.id}:${it.side}:${it.body}:${it.position.row},${it.position.column}:${it.heroId}:${it.cooldown}:${it.ultimateCharge}:${it.storedPieceId}:${it.blindTurns}:${it.stunnedThroughTurn}:${it.startingColor}:${it.stunned}:${it.potted}:${it.invisible}:${it.silenced}:${it.resourcesVisible}:${it.entangled}:${it.tree}:${it.protected}" }
        Gdx.files.absolute("$path.state.txt").writeString("match=${state?.matchId}\nversion=${state?.version}\nactive=${state?.activeSide}\nturn=${state?.turnNumber}\neconomy=${state?.economy}\nterrain=${state?.terrain}\nlife=${state?.life}\nfinal=${state?.final}\nlightning=${state?.lightning}\nevents=${state?.events?.map { event -> event.copy(effectAttributes = event.effectAttributes.toSortedMap()) }}\nvisuals=${session.visuals.startedCount}\n$board\n", false, "UTF-8")
        if (nextThreeHeroesSmokeEnabled && state?.turnNumber == 8 && session.visuals.startedCount == 6)
            println("NEXT_THREE_HEROES_UI_SMOKE_PASSED: six abilities, statuses, turn8, six visuals, reconnect without replay; viewer=${state.viewerSide}; version=${state.version}")
        if (terrainTrioSmokeEnabled && state?.turnNumber == 9 && threeResumed)
            println("TERRAIN_TRIO_UI_SMOKE_PASSED: six abilities across recipient projections, terrain reactions, turn9, reconnect without replay; viewer=${state.viewerSide}; version=${state.version}; visuals=${session.visuals.startedCount}")
        if (lifeTrioSmokeEnabled && state?.turnNumber == 12 && threeResumed) println("LIFE_TRIO_UI_SMOKE_PASSED: six abilities, lifecycle effects, turn12, reconnect without replay; viewer=${state.viewerSide}; version=${state.version}; visuals=${session.visuals.startedCount}")
        if (finalFiveSmokeEnabled && state?.turnNumber == 15 && threeResumed) println("FINAL_FIVE_UI_SMOKE_PASSED: ten native abilities plus borrowed shapeshift, two-stage selection, projection privacy, time skip, reconnect without replay; viewer=${state.viewerSide}; version=${state.version}; visuals=${session.visuals.startedCount}")
        println("ONLINE_UI_SMOKE_CAPTURE: $path; version=${state?.version}; turn=${state?.turnNumber}; viewer=${state?.viewerSide}")
    }
    private fun saveFrame(path: String) {
        val image = com.badlogic.gdx.graphics.Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
        com.badlogic.gdx.graphics.PixmapIO.writePNG(Gdx.files.absolute(path), image, 6, true)
        image.dispose()
    }
    private fun shopButton(open: () -> Unit): ImageButton {
        val icon = TextureRegionDrawable(assets.uiSprite(MatchHudArt.SHOP))
        val style = ImageButton.ImageButtonStyle().apply {
            imageUp = icon
            imageOver = icon.tint(Color(1f, .94f, .8f, 1f))
            imageDown = icon.tint(Color(.7f, .65f, .55f, 1f))
            imageDisabled = icon.tint(Color(.5f, .5f, .5f, .75f))
            pressedOffsetY = -3f
        }
        return ImageButton(style).apply {
            name = "online-shop-open"
            image.setScaling(Scaling.fit)
            imageCell.grow()
            setProgrammaticChangeEvents(false)
            addListener(object : ChangeListener() {
                override fun changed(event: ChangeEvent?, actor: Actor?) {
                    if (!isDisabled) open()
                }
            })
        }
    }

    private fun dismissShop() {
        val buyer = shop.pieceId
        shop.close()
        if (buyer != null && session.connected && session.selectedPiece == null &&
            session.state?.pieces?.any { it.id == buyer && it.side == session.state?.viewerSide } == true) {
            session.select(buyer)
        }
    }

    private fun openPauseMenu() {
        heroHud.hideHelp()
        drag.cancel()
        shop.close()
        sandboxEditor?.cancelPlacement()
        sandboxEditor?.isVisible = false
        stage.keyboardFocus = null
        stage.scrollFocus = null
        pauseMenu.isVisible = true
        pauseMenu.toFront()
    }

    override fun back() {
        drag.cancel()
        if (bag.window.isVisible) { bag.window.close(); return }
        if(sandboxEditor?.isVisible == true) { sandboxEditor.isVisible=false; return }
        if (shop.isVisible) {
            dismissShop()
            return
        }
        if (pauseMenu.isVisible) pauseMenu.isVisible = false else openPauseMenu()
    }

    private fun leaveMatch() {
        if (!session.sandbox && session.state?.outcome?.finished == true) {
            navigation.pendingResult(if (session.completionStatus == org.mobachess.session.online.OnlineCompletionStatus.BACKEND_CONFIRMED) null else session.currentMatchId)
        }
        navigation.menu()
    }
    override fun drawBackground() {
        batch.draw(assets.texture(assets.matchBackgroundPath), 0f, 0f, 1600f, 900f)
        batch.draw(assets.texture(assets.boardPath), geometry.x, geometry.y, geometry.width, geometry.height)
        coordinates.draw(batch, geometry)
        session.targets.filter(session.sightPulses::canTargetSquare).forEach { square ->
            cellHighlights.draw(batch,geometry,Position(square.row,square.column),
                if(session.destroyingSight) sightAttackHighlight else moveHighlight)
        }
        session.state?.pieces?.firstOrNull { it.id==session.selectedPiece && session.sightPulses.pieceAlpha(it.id)>0f }?.let {
            cellHighlights.draw(batch,geometry,Position(it.position.row,it.position.column),selectedHighlight)
        }
        session.state?.let { lifeRenderer.ground(batch, geometry, it, session.visuals); terrainRenderer.ground(batch, geometry, it, session.visuals); sightPulseRenderer.draw(batch, geometry, it, session.sightPulses); terrainRenderer.mines(batch, geometry, it, session.sightPulses::mineAlpha) }
        org.mobachess.presentation.KingThreatPresentation.online(session.state)?.squares?.forEach {
            cellHighlights.draw(batch, geometry, it, Color(1f, .12f, .10f, .48f))
        }
        session.state?.let { castFlashes.draw(batch,it,session.visuals,geometry,session.sightPulses::pieceAlpha) }
        session.state?.let { boardItemsRenderer.draw(batch, geometry, it, opacity = session.sightPulses::sightAlpha) }
        bountyCoinRenderer.draw(batch,geometry,session.bountyCoins)
        abilityRenderer.yarnWraps(batch, geometry, session.visuals, front = false)
        val terrainAnimated = session.visuals.terrainActive.filter { it.ability in setOf("BOG_CAPTURE", "PLANT_MINE", org.mobachess.presentation.animation.BolotnikArt.VOLLEY) }.mapNotNull { it.actor?.id }.toSet()
        val draggedIds = drag.pieceId?.takeIf(drag::isFloating)?.let { setOf(it) } ?: emptySet()
        val movementIds = session.movements.active.map { it.piece.id }.toSet()
        val heroHidden = lifeRenderer.hidden(session.visuals) +
            (session.state?.let { finalRenderer.hidden(it,session.visuals) } ?: emptySet())
        val animated = session.visuals.active.filter { it.animatedPiece }.map { it.target.id }.toSet()
        session.state?.pieces?.filter { it.id !in draggedIds && it.id !in animated && it.id !in terrainAnimated && it.id !in heroHidden && it.id !in movementIds }?.sortedByDescending { geometry.display(Position(it.position.row, it.position.column)).row }?.forEach { piece ->
            val frame = session.warriorSummons.frame(piece.id)
            if (frame != null && warriorRenderer.draw(batch, geometry, piece, frame,
                    session.sightPulses.pieceAlpha(piece.id) * if (piece.invisible) .55f else 1f)) return@forEach
            abilityRenderer.piece(batch, geometry, session.state?.let { finalRenderer.displayed(it,piece) } ?: piece, piece.id == (shop.pieceId ?: session.selectedPiece), opacity = if (piece.invisible) .55f else 1f, treeGrowth = session.visuals.terrainActive.lastOrNull { it.ability == "leshy.wooded" && session.state?.life?.trees?.any { tree -> tree.targetId == piece.id && tree.castTurn == it.event.turnNumber.toLong() } == true }?.let { it.age / 1.7f } ?: 1f)
        }
        session.state?.let { state ->
            moveRenderer.draw(batch,geometry,state,session.movements,abilityRenderer,animated + terrainAnimated + heroHidden + draggedIds)
            boardItemsRenderer.draw(batch, geometry, state, foreground = true, opacity = session.sightPulses::sightAlpha)
        }
        abilityRenderer.draw(batch, geometry, session.visuals)
        terrainRenderer.effects(batch, geometry, session.visuals, abilityRenderer)
        session.state?.let { lifeRenderer.effects(batch, geometry, it, session.visuals, abilityRenderer); finalRenderer.effects(batch, geometry, it, session.visuals, abilityRenderer) }
        session.state?.let { state ->
            state.pieces.firstOrNull { it.id in draggedIds }?.let { piece ->
                val pose = drag.pose(piece)
                abilityRenderer.piece(batch,geometry,org.mobachess.presentation.OnlinePieceAppearance.displayed(state,piece),
                    anchor=pose.anchor,depth=pose.depth,ground=pose.ground,rotation=pose.rotation,
                    opacity=if(piece.invisible) .55f else 1f)
            }
        }
        session.state?.let { state ->
            rootConsumptionRenderer.draw(batch,geometry,state,session.rootConsumption) { id ->
                state.pieces.firstOrNull { it.id == id && drag.isFloating(id) }?.let(drag::pose)
                    ?: session.visuals.terrainActive.firstOrNull { it.event.actorId == id && it.volley != null }?.let { it.volley!!.pose(it.age,geometry) }
                    ?: session.movements.active.firstOrNull { it.piece.id == id }?.pose(geometry)
            }
        }
        batch.color = Color.WHITE
    }
    override fun hide() { heroHud.hideHelp(); super.hide() }
    override fun dispose() { bag.dispose(); boardSoundPlayer.dispose(); heroHud.hideHelp(); castFlashes.dispose(); rootConsumptionRenderer.dispose(); if (!transferred) session.close(); finalRenderer.dispose(); lifeRenderer.dispose(); terrainRenderer.dispose(); abilityRenderer.dispose(); super.dispose() }
}

internal class OnlineMatchInput(
    private val session: OnlineGameSession,
    vararg processors: InputProcessor,
    private val onDeselect: () -> Unit = {},
    private val modalOpen: () -> Boolean = { false },
) : InputMultiplexer(*processors) {
    override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean =
        if (modalOpen()) super.touchDown(screenX, screenY, pointer, button) else when (button) {
            Input.Buttons.RIGHT -> {
                session.clearSelection()
                onDeselect()
                true
            }
            Input.Buttons.LEFT -> super.touchDown(screenX, screenY, pointer, button)
            else -> false
        }
}




