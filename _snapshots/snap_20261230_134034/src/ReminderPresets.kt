package com.arczi.osiris

import android.content.Context

enum class ReminderScene {
    POT, BURN, OVEN, KETTLE, LAUNDRY,
    DATE, DOG, GIRLFRIEND, WIFE, HUSBAND, BOYFRIEND,
    DOCTOR, WORK, SLEEP,
    FLIGHT, AIRPORT, PACK, LEAVE, FERRY, SHIP, TAXI,
    NAMEDAY, ANNIVERSARY, BIRTHDAY, WEDDING, CHRISTMAS,
    HAIRCUT, GYM, SHOPPING, SCHOOL, VET, BILLS, CAR,
    CUSTOM
}

enum class ReminderUrgency { IDLE, SOON, DUE }

data class ReminderPreset(
    val key: String,
    val emoji: String,
    val scene: ReminderScene,
    val defaultDelayMin: Int = 15
)

object ReminderPresets {
    val all: List<ReminderPreset> = listOf(
        ReminderPreset("reminder_cooking_pot", "🤯", ReminderScene.POT, 15),
        ReminderPreset("reminder_cooking_burn", "🚒", ReminderScene.BURN, 10),
        ReminderPreset("reminder_cooking_oven", "🥏", ReminderScene.OVEN, 20),
        ReminderPreset("reminder_tea_water", "🫠", ReminderScene.KETTLE, 5),
        ReminderPreset("reminder_laundry", "🤢", ReminderScene.LAUNDRY, 30),
        ReminderPreset("reminder_date_general", "🤡", ReminderScene.DATE, 60),
        ReminderPreset("reminder_dog_walk", "🐶", ReminderScene.DOG, 20),
        ReminderPreset("reminder_girlfriend", "🙄", ReminderScene.GIRLFRIEND, 15),
        ReminderPreset("reminder_wife", "👀", ReminderScene.WIFE, 10),
        ReminderPreset("reminder_husband", "🫣", ReminderScene.HUSBAND, 10),
        ReminderPreset("reminder_boyfriend", "🤦", ReminderScene.BOYFRIEND, 15),
        ReminderPreset("reminder_doctor", "🤒", ReminderScene.DOCTOR, 45),
        ReminderPreset("reminder_work", "🧟", ReminderScene.WORK, 30),
        ReminderPreset("reminder_bedtime", "🦉", ReminderScene.SLEEP, 60),
        ReminderPreset("reminder_flight_boarding", "🏃", ReminderScene.FLIGHT, 60),
        ReminderPreset("reminder_flight_airport", "😱", ReminderScene.AIRPORT, 120),
        ReminderPreset("reminder_trip_pack", "🪤", ReminderScene.PACK, 90),
        ReminderPreset("reminder_trip_leave", "💨", ReminderScene.LEAVE, 30),
        ReminderPreset("reminder_ferry", "🛟", ReminderScene.FERRY, 60),
        ReminderPreset("reminder_ship", "⚓", ReminderScene.SHIP, 90),
        ReminderPreset("reminder_taxi", "💸", ReminderScene.TAXI, 10),
        ReminderPreset("reminder_nameday", "😬", ReminderScene.NAMEDAY, 60),
        ReminderPreset("reminder_anniversary", "🥀", ReminderScene.ANNIVERSARY, 120),
        ReminderPreset("reminder_birthday", "🤡", ReminderScene.BIRTHDAY, 60),
        ReminderPreset("reminder_wedding", "🕺", ReminderScene.WEDDING, 120),
        ReminderPreset("reminder_christmas", "🎅", ReminderScene.CHRISTMAS, 120),
        ReminderPreset("reminder_haircut", "🐑", ReminderScene.HAIRCUT, 45),
        ReminderPreset("reminder_gym", "🏋️", ReminderScene.GYM, 30),
        ReminderPreset("reminder_shopping", "🦗", ReminderScene.SHOPPING, 30),
        ReminderPreset("reminder_school", "📝", ReminderScene.SCHOOL, 45),
        ReminderPreset("reminder_vet", "😼", ReminderScene.VET, 45),
        ReminderPreset("reminder_bills", "🕯️", ReminderScene.BILLS, 60),
        ReminderPreset("reminder_car_service", "🚨", ReminderScene.CAR, 60),
        ReminderPreset("reminder_custom", "🤪", ReminderScene.CUSTOM, 15)
    )
    val customEmojis = listOf("🤡", "🤯", "🦥", "💸", "🧟", "🙄", "😱", "🤪")
    fun resolveText(context: Context, key: String): String {
        val id = context.resources.getIdentifier(key, "string", context.packageName)
        return if (id != 0) context.getString(id) else key
    }
}