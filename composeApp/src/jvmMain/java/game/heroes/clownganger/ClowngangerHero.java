package game.heroes.clownganger;

import game.heroes.Abilities;
import game.heroes.AbilityMove;
import game.state.CastlingRights;
import rules.standard.MoveValidator;
import rules.moba.AttackRules;
import java.util.List;
import java.util.ArrayList;
import game.heroes.AbilityCost;
import game.heroes.AbilityEventDetails;
import game.heroes.AbilityRequest;
import game.heroes.AbstractHero;
import game.heroes.HeroActionContext;
import game.heroes.HeroEffect;
import game.moves.AbilityRejection;
import game.state.PieceState;
import java.util.HashMap;
import java.util.Objects;
import java.util.function.Predicate;
import model.Position;

/** Геометрия коробки и иллюзии; жизненным циклом двойника управляет ClownMechanic. */
public final class ClowngangerHero extends AbstractHero {
    private final ClowngangerRules rules;

    public ClowngangerHero(ClowngangerRules rules) {
        super(ClowngangerDefinition.INSTANCE, ClowngangerAbility.getAbilities(), ClowngangerAbility.ILLUSION,
                Objects.requireNonNull(rules, "rules").ultimateCaptures());
        this.rules = rules;
    }

    @Override protected HeroEffect previewAvailable(HeroActionContext context, PieceState actor, PieceState target,
                                                    AbilityRequest request) {
        if (request.ability() == ClowngangerAbility.ILLUSION && request.destination() != null) {
            if (request.target().equals(request.destination()) || context.pieceAt(request.target()) != null)
                return HeroEffect.rejected(AbilityRejection.INVALID_ABILITY_TARGET);
            var valid = MoveValidator.validate(context.field(), actor.color(), actor.position(),
                    request.target(), CastlingRights.none(), null, null,
                    AttackRules.blindSquares(context), context.terrain().hostileSquares(context.pieces(), actor.color()),
                    context.terrain().hostileSquares(context.pieces(), MoveValidator.opposite(actor.color())),
                    false, context.passageObstacles());
            if (!valid.isSuccess()) return HeroEffect.rejected(valid);
            return HeroEffect.empty().withCost(AbilityCost.ultimate(ultimateCaptures()))
                    .withOperations(new ClownMechanic.Create(actor, request.target(), true));
        }
        HeroEffect effect = calculate(square -> context.pieceAt(square) == null, actor, target, request.target(),
                request.ability(), context.currentTurn());
        return effect.result().isSuccess() && request.ability() == ClowngangerAbility.ILLUSION
                ? effect.withOperations(new ClownMechanic.Create(actor, request.target())) : effect;
    }

    @Override public AbilityMove followUpMove(AbilityRequest request) {
        return request.ability() == ClowngangerAbility.ILLUSION && request.destination() != null
                ? new AbilityMove(request.actor(), request.destination()) : null;
    }

    @Override public List<AbilityRequest> requests(HeroActionContext context, PieceState actor,
                                                  Abilities ability, boolean borrowed) {
        if (ability != ClowngangerAbility.ILLUSION) return super.requests(context, actor, ability, borrowed);
        var figure = context.field().createFigure(actor.type(), actor.position(), actor.color());
        var candidates = MoveValidator.candidates(context.field(), figure, CastlingRights.none(), null);
        var destinations = new ArrayList<>(candidates.getCanMove());
        destinations.addAll(candidates.getCanAttack());
        var result = new ArrayList<AbilityRequest>();
        for (var first : candidates.getCanMove()) for (var second : destinations)
            if (!first.equals(second)) result.add(new AbilityRequest(actor.position(), ability, first, second, borrowed));
        return List.copyOf(result);
    }

    private HeroEffect calculate(Predicate<Position> vacant, PieceState actor, PieceState target, Position square,
                                 Abilities ability, long turn) {
        var updates = new HashMap<Long, PieceState>();
        updates.put(actor.id(), actor);
        if (ability == ClowngangerAbility.BOX) {
            if (target == null || target.color() != actor.color())
                return HeroEffect.rejected(AbilityRejection.INVALID_ABILITY_TARGET);
            if (distance(actor.position(), square) > 3)
                return HeroEffect.rejected(AbilityRejection.ABILITY_OUT_OF_RANGE);
            updates.put(target.id(), target.withBox(Math.addExact(turn, 2L * rules.boxTurns())));
            return HeroEffect.success(updates).withCost(AbilityCost.cooldown(rules.boxCooldown()));
        }
        if (ability != ClowngangerAbility.ILLUSION) return HeroEffect.rejected(AbilityRejection.NO_ABILITY);
        if (distance(actor.position(), square) != 1 || !vacant.test(square))
            return HeroEffect.rejected(AbilityRejection.INVALID_ABILITY_TARGET);
        return HeroEffect.success(updates).withCost(AbilityCost.ultimate(ultimateCaptures()));
    }

    @Override public AbilityEventDetails abilityEventDetails(HeroActionContext before, HeroActionContext after,
            PieceState actor, PieceState target, AbilityRequest request) {
        if (request.ability() != ClowngangerAbility.ILLUSION)
            return super.abilityEventDetails(before, after, actor, target, request);
        var born = after.clown().illusions().values().stream()
                .filter(illusion -> illusion.sourceId() == actor.id() && illusion.bornTurn() == after.currentTurn())
                .findFirst().orElseThrow();
        return new AbilityEventDetails(born.id(), born.bornAt(), null);
    }

    @Override public String abilityMessage(HeroActionContext before, HeroActionContext after, PieceState actor,
                                          PieceState target, AbilityRequest request) {
        return request.ability() == ClowngangerAbility.BOX
                ? "Clownganger: коробка на " + cell(request.target())
                : "Clownganger: двойник на " + cell(request.target());
    }

    private static int distance(Position a, Position b) {
        return Math.max(Math.abs(a.getRow() - b.getRow()), Math.abs(a.getColumn() - b.getColumn()));
    }

    private static String cell(Position square) {
        return square == null ? "—" : String.valueOf((char) ('a' + square.getColumn())) + (square.getRow() + 1);
    }
}
