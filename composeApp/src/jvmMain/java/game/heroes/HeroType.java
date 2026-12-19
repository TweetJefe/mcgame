package game.heroes;

/** Hero identity independent of its chess body. Descriptions belong to HeroDefinition. */
public enum HeroType {
    SHIVA,
    LESHY,
    PHOENIX,
    SUPERNOVA,
    STRIX,
    SUN_WUKONG,
    KIKIMORA,
    CHRONOMLIN,
    CLOWNGANGER,
    ILLUSION,
    MOLEMINER,
    ZEUS,
    NONE,
    PUDGE,
    LUMESHARD,
    BOUNTY_CROW,
    BOLOTNIK,
    IZBA,
    BABA_YAGA,
    GINSENG,
    FAUN,
    ARES,
    KRAMPUS;

    /** Identities implemented by the legacy local engine. */
    public static HeroType[] localValues() {
        return java.util.Arrays.stream(values()).filter(type -> type != KRAMPUS).toArray(HeroType[]::new);
    }
}
