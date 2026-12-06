package game.heroes;

import java.util.Objects;
import model.Position;

/** Обычный ход после эффекта способности, завершающий весь ход игрока. */
public record AbilityMove(Position from, Position to) {
    public AbilityMove {
        Objects.requireNonNull(from);
        Objects.requireNonNull(to);
    }
}
