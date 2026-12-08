package org.mobachess.presentation.animation

/** Только публичные ID событий; скрытые связи и кадры истории не восстанавливаются. */
object OnlineFinalEvents {
    val abilities = setOf("DISPLACE", "COPY_SPELL", "BOX", "ILLUSION", "sunwukong.shapeshift", "sunwukong.clone", "strix.rewind", "strix.timeSkip", "shiva.lotus", "shiva.rebirth")
    val effects = setOf("clown.deployed", "sunwukong.shift", "sunwukong.revert", "sunwukong.cloned", "strix.rewound", "shiva.planted", "shiva.expired", "shiva.revived", "shiva.dispelled")
}
