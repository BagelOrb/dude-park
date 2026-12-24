package com.bagelorb.dudepark.core.ui

import androidx.annotation.DrawableRes
import com.bagelorb.dudepark.R

/** The logos a park pin can have; [option] is the stored value of the `pins.*Icon` settings. */
enum class PinIcon(val option: String, @param:DrawableRes val drawable: Int) {
    CAR("car", R.drawable.ic_pin_car),
    ELECTRIC_CAR("electricCar", R.drawable.ic_pin_electric_car),
    VAN("van", R.drawable.ic_pin_van),
    TRUCK("truck", R.drawable.ic_pin_truck),
    BUS("bus", R.drawable.ic_pin_bus),
    TRAIN("train", R.drawable.ic_pin_train),
    MOTORCYCLE("motorcycle", R.drawable.ic_pin_motorcycle),
    MOPED("moped", R.drawable.ic_pin_moped),
    SCOOTER("scooter", R.drawable.ic_pin_scooter),
    BICYCLE("bicycle", R.drawable.ic_pin_bicycle),
    CYCLIST("cyclist", R.drawable.ic_pin_cyclist),
    ELECTRIC_BICYCLE("electricBicycle", R.drawable.ic_pin_electric_bicycle),
    PARKING("parking", R.drawable.ic_pin_parking),
    STAR("star", R.drawable.ic_pin_star),
    HEART("heart", R.drawable.ic_pin_heart),
    ;

    companion object {
        fun of(option: String): PinIcon = entries.first { it.option == option }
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
    }
}

/** How the park pins of one kind of transport look. */
data class PinLook(val icon: PinIcon, val color: PinColor)
