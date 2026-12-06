package org.mobachess

import game.core.Game
import game.heroes.AbilityRequest
import game.heroes.HeroType
import game.heroes.HeroRules
import game.heroes.clownganger.ClowngangerDefinition
import game.heroes.clownganger.ClowngangerRules
import game.heroes.bolotnik.BolotnikAbility
import game.heroes.ginseng.GinsengAbility
import game.heroes.ginseng.GinsengDefinition
import game.heroes.ginseng.GinsengRules
import game.persistence.GameSaveFile
import game.heroes.clownganger.ClownState
import game.heroes.clownganger.ClownMechanic
import org.mobachess.presentation.MatchController
import org.mobachess.presentation.AbilityChoice
import org.mobachess.session.LocalGameSession
import org.mobachess.render.ClownSplitRenderer
import org.mobachess.render.BoardGeometry
import game.state.GamePosition
import game.state.CastlingRights
import model.Field
import model.figures.Empty
import model.figures.Bishop
import model.figures.Rook
import game.heroes.clownganger.ClowngangerAbility
import model.FigureColor
import model.Position
import model.figures.King
import model.figures.Knight
import model.figures.Pawn
import org.junit.Assert.*
import org.junit.Test

class ClownSplitTest {
    private fun p(cell: String) = Position(cell[1] - '1', cell[0] - 'a')
    fun ready(free: Boolean = true, ginseng: Boolean = false): Game {
        val field = Field(8)
        val board = (0..7).flatMap { row -> (0..7).map { column -> Position(row,column) } }
            .associateWith { field.createFigure(Empty::class.java,it,FigureColor.NONE) }.toMutableMap()
        board[p("a1")] = field.createFigure(King::class.java,p("a1"),FigureColor.WHITE)
        board[p("h8")] = field.createFigure(King::class.java,p("h8"),FigureColor.BLACK)
        board[p("d4")] = field.createFigure(Knight::class.java,p("d4"),FigureColor.WHITE)
        board[p("e6")] = field.createFigure(Pawn::class.java,p("e6"),FigureColor.BLACK)
        if (ginseng) board[p("c8")] = field.createFigure(Bishop::class.java,p("c8"),FigureColor.BLACK)
        val heroes = mutableMapOf(p("d4") to HeroType.CLOWNGANGER)
        if (ginseng) heroes[p("c8")] = HeroType.GINSENG
        return Game.fromMobaPosition(GamePosition(board,FigureColor.WHITE,CastlingRights.none(),null,0),
            heroes, HeroRules.defaults().with(ClowngangerDefinition.INSTANCE,
                ClowngangerRules(3,1,2,if (free) 0 else 1)).with(GinsengDefinition.INSTANCE,GinsengRules(3,0))) { 0L }
    }

    @Test fun picksArePreviewedWithoutMutationAndCaptureCompletesTurnAtomically() {
        val game = ready()
        val before = game.snapshot
        assertTrue(p("f5") in game.getAbilityTargets(p("d4"), ClowngangerAbility.ILLUSION))
        assertTrue(p("e6") in game.getAbilityDestinations(p("d4"), ClowngangerAbility.ILLUSION, p("f5")))
        assertEquals(before, game.snapshot)
        assertTrue(game.useAbility(game.currentPlayer, AbilityRequest(p("d4"), ClowngangerAbility.ILLUSION,
            p("f5"), p("e6"), false)).isSuccess)
        val after = game.snapshot
        assertEquals(HeroType.ILLUSION, after.pieceAt(p("f5")).hero())
        assertEquals(HeroType.CLOWNGANGER, after.pieceAt(p("e6")).hero())
        assertNull(after.pieceAt(p("d4")))
        assertEquals(FigureColor.BLACK, after.active())
        assertEquals(before.turn().number() + 1, after.turn().number())
        assertTrue(after.pieces()[before.pieceAt(p("e6")).id()]!!.isRemoved)
        val loaded = Game.fromSnapshot(GameSaveFile.decode(GameSaveFile.encode(after)))
        assertEquals(after.clown(), loaded.snapshot.clown())
        assertEquals(after.active(), loaded.snapshot.active())
    }

    @Test fun illusionCannotCaptureAndInvalidPairsDoNotSpendAnything() {
        val game = ready()
        val before = game.snapshot
        for ((first, second) in listOf("e6" to "f5", "f5" to "f5", "f5" to "e5")) {
            assertFalse(game.useAbility(game.currentPlayer, AbilityRequest(p("d4"), ClowngangerAbility.ILLUSION,
                p(first), p(second), false)).isSuccess)
            assertEquals(before, game.snapshot)
        }
        assertFalse(p("e6") in game.getAbilityTargets(p("d4"), ClowngangerAbility.ILLUSION))
    }

    @Test fun controllerKeepsFirstPickLocalAndBothModelsStartTogetherAndLandAtTheirActualCells() {
        val game = ready()
        val before = game.snapshot
        val session = LocalGameSession(game)
        val controller = MatchController(session)
        val visual = ClownSplitRenderer()
        visual.update(session,before,0f)
        controller.click(p("d4"))
        controller.choose(AbilityChoice(ClowngangerAbility.ILLUSION))
        controller.click(p("f5"))
        assertEquals(before,game.snapshot)
        assertEquals(p("f5"),controller.target)
        controller.click(p("e6"))
        assertEquals(FigureColor.BLACK,game.snapshot.active())
        val after = game.snapshot
        val original = after.pieceAt(p("e6")).id()
        val illusion = after.pieceAt(p("f5")).id()
        visual.update(session,after,0f)
        val geometry = BoardGeometry()
        assertEquals(geometry.anchor(p("d4")),visual.pose(original,geometry)!!.anchor)
        assertEquals(geometry.anchor(p("d4")),visual.pose(illusion,geometry)!!.anchor)
        assertEquals(1,visual.retainedPieces().size)
        visual.update(session,after,ClownSplitRenderer.DURATION - .00001f)
        val a = visual.pose(original,geometry)!!.anchor
        val b = visual.pose(illusion,geometry)!!.anchor
        assertEquals(geometry.anchor(p("e6")).x,a.x,.01f)
        assertEquals(geometry.anchor(p("f5")).x,b.x,.01f)
        visual.update(session,after,.01f)
        assertNull(visual.pose(original,geometry))
        assertTrue(visual.retainedPieces().isEmpty())
    }

    @Test fun normalMoveReactionsStillResolveWhenTheOriginalEntersMud() {
        val game = Game.sandbox()
        check(game.placeEditorPiece(Knight::class.java,HeroType.CLOWNGANGER,FigureColor.WHITE,p("d4")).isSuccess)
        check(game.placeEditorPiece(Knight::class.java,HeroType.BOLOTNIK,FigureColor.BLACK,p("g8")).isSuccess)
        check(game.placeEditorPiece(Pawn::class.java,HeroType.NONE,FigureColor.BLACK,p("e6")).isSuccess)
        check(game.endTurn(game.currentPlayer).isSuccess)
        check(game.useAbility(game.currentPlayer,p("g8"),p("e6"),BolotnikAbility.MUD).isSuccess)
        check(game.endTurn(game.currentPlayer).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer,AbilityRequest(p("d4"),ClowngangerAbility.ILLUSION,p("f5"),p("e6"),false)).isSuccess)
        assertEquals(HeroType.BOLOTNIK,game.snapshot.pieceAt(p("e6")).hero())
        assertNull(game.snapshot.pieceAt(p("f5")))
        assertEquals(FigureColor.BLACK,game.snapshot.active())
    }

    @Test fun deploymentRequiresAnUnusedOrdinaryMoveAndSpendsOneCapture() {
        val game = ready(free = false)
        assertTrue(game.moveFigure(game.currentPlayer,p("d4"),p("e6")).isSuccess)
        val before = game.snapshot
        assertEquals(1,before.pieceAt(p("e6")).ultimateCharge())
        assertFalse(game.useAbility(game.currentPlayer,AbilityRequest(p("e6"),ClowngangerAbility.ILLUSION,p("g5"),p("f4"),false)).isSuccess)
        assertEquals(before,game.snapshot)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        assertTrue(game.moveFigure(game.currentPlayer,p("h8"),p("h7")).isSuccess)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer,AbilityRequest(p("e6"),ClowngangerAbility.ILLUSION,p("g5"),p("f4"),false)).isSuccess)
        assertEquals(0,game.snapshot.pieceAt(p("f4")).ultimateCharge())
        Game.fromSnapshot(game.snapshot)
    }

    @Test fun ginsengUsesTheSameTwoStageDeploymentWithItsActualBishopMovement() {
        val game = ready(ginseng = true)
        assertTrue(game.useAbility(game.currentPlayer,AbilityRequest(p("d4"),ClowngangerAbility.ILLUSION,p("f5"),p("e6"),false)).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer,p("c8"),p("e6"),GinsengAbility.COPY_SPELL).isSuccess)
        assertTrue(game.moveFigure(game.currentPlayer,p("c8"),p("b7")).isSuccess)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        assertTrue(game.moveFigure(game.currentPlayer,p("e6"),p("c5")).isSuccess)
        assertTrue(game.endTurn(game.currentPlayer).isSuccess)
        assertTrue(game.useAbility(game.currentPlayer,AbilityRequest(p("b7"),ClowngangerAbility.ILLUSION,p("a6"),p("d5"),true)).isSuccess)
        assertEquals(HeroType.GINSENG,game.snapshot.pieceAt(p("d5")).hero())
        assertEquals(Bishop::class.java,game.snapshot.pieceAt(p("a6")).type())
        assertEquals(HeroType.ILLUSION,game.snapshot.pieceAt(p("a6")).hero())
        assertEquals(FigureColor.WHITE,game.snapshot.active())
        assertTrue(game.snapshot.spells().borrowed().isEmpty())
        Game.fromSnapshot(game.snapshot)
    }

    @Test fun openingTheOwnKingRejectsTheWholeDeployment() {
        val game = Game.sandbox()
        check(game.placeEditorPiece(King::class.java,HeroType.NONE,FigureColor.WHITE,p("d1")).isSuccess)
        check(game.placeEditorPiece(King::class.java,HeroType.NONE,FigureColor.BLACK,p("h8")).isSuccess)
        check(game.placeEditorPiece(Knight::class.java,HeroType.CLOWNGANGER,FigureColor.WHITE,p("d4")).isSuccess)
        check(game.placeEditorPiece(Rook::class.java,HeroType.NONE,FigureColor.BLACK,p("d8")).isSuccess)
        val before = game.snapshot
        assertFalse(game.useAbility(game.currentPlayer,AbilityRequest(p("d4"),ClowngangerAbility.ILLUSION,p("f5"),p("e6"),false)).isSuccess)
        assertEquals(before,game.snapshot)
    }
}
