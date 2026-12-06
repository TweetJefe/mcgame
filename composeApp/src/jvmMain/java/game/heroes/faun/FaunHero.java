package game.heroes.faun;

import game.heroes.Abilities;
import game.heroes.AbilityCost;
import game.heroes.AbilityRequest;
import game.heroes.AbstractHero;
import game.heroes.HeroActionContext;
import game.heroes.HeroEffect;
import game.moves.AbilityRejection;
import game.state.PieceState;
import java.util.Map;
import java.util.Objects;
import model.Position;

/** Неизменяемая стратегия: геометрия и эффекты героя, общие проверки предоставляет база. */
public final class FaunHero extends AbstractHero {
    private final FaunRules rules;

    public FaunHero(FaunRules rules) {
        super(FaunDefinition.INSTANCE, FaunAbility.getAbilities(), FaunAbility.INVISIBILITY,
                Objects.requireNonNull(rules, "rules").ultimateCaptures());
        this.rules = rules;
    }

    @Override protected HeroEffect previewAvailable(HeroActionContext context, PieceState actor,
                                                    PieceState target, AbilityRequest request) {
        return effect(actor, request.target(), request.ability());
    }

    private HeroEffect effect(PieceState actor, Position square, Abilities ability) {
        if (ability == FaunAbility.CLOUD) {
            if (square == null) return HeroEffect.rejected(AbilityRejection.INVALID_ABILITY_TARGET);
            int rowDistance = Math.abs(square.getRow() - actor.position().getRow());
            int columnDistance = Math.abs(square.getColumn() - actor.position().getColumn());
            if (Math.max(rowDistance, columnDistance) > 2
                    || (rowDistance != 0 && columnDistance != 0 && rowDistance != columnDistance))
                return HeroEffect.rejected(AbilityRejection.ABILITY_OUT_OF_RANGE);
            return HeroEffect.success(Map.of(actor.id(), actor)).withCost(AbilityCost.cooldown(rules.cloudCooldown()));
        }
        return HeroEffect.success(Map.of(actor.id(), actor)).withCost(AbilityCost.ultimate(ultimateCaptures()));
    }

    @Override public String abilityMessage(HeroActionContext before, HeroActionContext after, PieceState actor,
                                           PieceState target, AbilityRequest request) {
        return request.ability() == FaunAbility.CLOUD
                ? "Faun: туча с центром " + cell(request.target()) : "Faun: стал невидимым";
    }

    private static String cell(Position square) {
        return square == null ? "—" : String.valueOf((char) ('a' + square.getColumn())) + (square.getRow() + 1);
    }
}
