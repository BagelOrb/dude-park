package com.bagelorb.dudepark.core.ui

import androidx.annotation.DrawableRes
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.Picture
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.model.isGuess

/**
 * The logos a park pin can have; [option] is the stored value of the `pins.*Icon` settings. [transport] is what a vehicle with it moves
 * as, null when the logo doesn't tell: a moped or a scooter can be as slow as a bicycle.
 */
enum class PinIcon(val option: String, @param:DrawableRes val drawable: Int, val transport: Transport? = null) {
    CAR("car", R.drawable.ic_pin_car, Transport.VEHICLE),
    ELECTRIC_CAR("electricCar", R.drawable.ic_pin_electric_car, Transport.VEHICLE),
    VAN("van", R.drawable.ic_pin_van, Transport.VEHICLE),
    TRUCK("truck", R.drawable.ic_pin_truck, Transport.VEHICLE),
    BUS("bus", R.drawable.ic_pin_bus, Transport.VEHICLE),
    TRAIN("train", R.drawable.ic_pin_train, Transport.VEHICLE),
    MOTORCYCLE("motorcycle", R.drawable.ic_pin_motorcycle, Transport.VEHICLE),
    MOPED("moped", R.drawable.ic_pin_moped),
    SCOOTER("scooter", R.drawable.ic_pin_scooter),
    BICYCLE("bicycle", R.drawable.ic_pin_bicycle, Transport.BICYCLE),
    CYCLIST("cyclist", R.drawable.ic_pin_cyclist, Transport.BICYCLE),
    ELECTRIC_BICYCLE("electricBicycle", R.drawable.ic_pin_electric_bicycle, Transport.BICYCLE),
    PARKING("parking", R.drawable.ic_pin_parking),
    STAR("star", R.drawable.ic_pin_star),
    HEART("heart", R.drawable.ic_pin_heart),
    ;

    companion object {
        fun of(option: String): PinIcon = entries.first { it.option == option }

        /** Null for an option this version of the app doesn't have. */
        fun find(option: String?): PinIcon? = entries.firstOrNull { it.option == option }
    }
}

/** The colours a park pin can have, each dark enough for a white logo; [option] is the stored value of the `pins.*Color` settings. */
enum class PinColor(val option: String, val argb: Int) {
    BLUE("blue", 0xFF257DE0.toInt()),
    GREEN("green", 0xFF008F72.toInt()),
    ORANGE("orange", 0xFFD9541E.toInt()),
    RED("red", 0xFFD32F2F.toInt()),
    PURPLE("purple", 0xFF7B3FC4.toInt()),
    PINK("pink", 0xFFC2337F.toInt()),
    BROWN("brown", 0xFF795548.toInt()),
    GREY("grey", 0xFF5F6368.toInt()),
    ;

    companion object {
        fun of(option: String): PinColor = entries.first { it.option == option }

        /** Null for an option this version of the app doesn't have. */
        fun find(option: String?): PinColor? = entries.firstOrNull { it.option == option }
    }
}

/**
 * How a park pin looks: a white [icon], or the [picture] if there is one, on a drop in the [color]. One that [is a guess][isGuess] is
 * see-through with a dashed outline.
 */
data class PinLook(val icon: PinIcon, val color: PinColor, val picture: Picture? = null, val isGuess: Boolean = false) {
    /**
     * This look with what was chosen for [vehicle] in place of what is of its transport; a guess unless it is or was
     * tracked.
     */
    fun of(vehicle: Vehicle?): PinLook = PinLook(
        PinIcon.find(vehicle?.icon) ?: icon, PinColor.find(vehicle?.color) ?: color, vehicle?.picture, isGuess = vehicle.isGuess,
    )
}
