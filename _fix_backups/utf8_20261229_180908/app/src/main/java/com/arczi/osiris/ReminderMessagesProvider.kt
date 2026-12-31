package com.arczi.osiris

object ReminderMessagesProvider {

    fun getMessages(theme: String, language: String): List<String> {
        return when (language.lowercase()) {
            "pl" -> getPolish(theme)
            "de" -> getGerman(theme)
            "en" -> getEnglish(theme)
            "fr" -> getFrench(theme)
            "es" -> getSpanish(theme)
            "ar" -> getArabic(theme)
            "ja" -> getJapanese(theme)
            else -> getEnglish(theme)
        }
    }

    private fun getPolish(theme: String): List<String> = when (theme) {
        "work" -> listOf(
            "Wstawaj, szef już udaje, że nie patrzy na zegarek",
            "Jeszcze pięć minut i naprawdę będziesz musiał tłumaczyć się z spóźnienia",
            "Kawa czeka. Mail od szefa też. Niestety oba",
            "Twój kanapowy tryb właśnie dostał wypowiedzenie",
            "Wstań. Ktoś musi kliknąć „jestem na spotkaniu”",
            "Jeszcze chwila i daily zacznie się bez Ciebie. I dobrze",
            "Szef nie dzwoni, bo wie, że i tak odbierzesz za późno",
            "Czas wstać. Kanapa będzie tu wieczorem",
            "Jeszcze jedna seria i naprawdę spóźnisz się do pracy",
            "Wstawaj. Ktoś musi zarabiać na tę kanapę i Netflixa"
        )
        "coffee" -> listOf(
            "Kawa sama się nie wypije. A Ty bez niej też nie ruszysz",
            "Czas na kawę. Mózg już wysłał oficjalną skargę",
            "Bez kawy dziś tylko teoria. Sprawdzone",
            "Kawa jest gotowa. Ty jeszcze nie",
            "Jeszcze minuta i kawa będzie zimna. Jak Twoja motywacja"
        )
        "doctor" -> listOf(
            "Czas na wizytę. Lekarz nie lubi, jak się spóźniasz bardziej niż Ty",
            "Nie zapomnij o lekarzu. On ma dzisiaj czas tylko dla Ciebie",
            "Wizyta za godzinę. Jeszcze zdążysz się ogarnąć",
            "Lekarz czeka. Ty też powinieneś wstać z kanapy"
        )
        "date" -> listOf(
            "Za godzinę randka. Prysznic i świeża koszula, nie kombinuj",
            "Randka się zbliża. Czas przestać udawać, że nie wiesz",
            "Za 45 minut randka. Jeszcze zdążysz wyglądać normalnie",
            "Czas na randkę. Nie przychodź w tym, w czym teraz siedzisz"
        )
        "dog" -> listOf(
            "Pies patrzy na Ciebie tym wzrokiem. Już wiesz, o co chodzi",
            "Pies czeka przy drzwiach. Ty jeszcze nie",
            "Spacer z psem. On już ma smycz w pysku",
            "Pies skrobie w drzwi. To nie jest sugestia"
        )
        "party" -> listOf(
            "Za dwie godziny impreza. Jeszcze zdążysz się ogarnąć… może",
            "Impreza się zbliża. Czas przestać udawać, że nie idziesz",
            "Za godzinę impreza. Świeża koszula nie zaszkodzi"
        )
        "alarm" -> listOf(
            "Wstawaj. Naprawdę. Teraz.",
            "To nie jest żart. Wstawaj",
            "Alarm. Koniec wymówek"
        )
        else -> listOf("Czas na przypomnienie", "Reminder time", "Zeit für die Erinnerung")
    }

    private fun getEnglish(theme: String): List<String> = when (theme) {
        "work" -> listOf(
            "Get up, the boss is already pretending not to check the time",
            "Five more minutes and you’ll actually have to explain why you’re late",
            "Coffee is waiting. So is that email from your boss. Unfortunately both",
            "Your couch mode just got a resignation letter",
            "Get up. Someone has to click “I’m in a meeting”",
            "One more episode and you’ll actually be late for work"
        )
        "coffee" -> listOf(
            "Coffee won’t drink itself. And you won’t move without it",
            "Time for coffee. Your brain already filed a complaint",
            "Without coffee today is just a theory"
        )
        "doctor" -> listOf(
            "Time for the appointment. The doctor hates lateness more than you do",
            "Don’t forget the doctor. He cleared his schedule just for you"
        )
        "date" -> listOf(
            "Date in an hour. Shower and a clean shirt, don’t overthink it",
            "The date is coming. Stop pretending you don’t know"
        )
        "dog" -> listOf(
            "The dog is giving you that look. You already know",
            "The dog is waiting by the door. You’re not"
        )
        "party" -> listOf(
            "Party in two hours. You might still have time to get ready… maybe",
            "The party is coming. Stop pretending you’re not going"
        )
        "alarm" -> listOf(
            "Get up. Really. Now.",
            "This is not a joke. Get up"
        )
        else -> listOf("Time for a reminder")
    }

    private fun getGerman(theme: String): List<String> = when (theme) {
        "work" -> listOf(
            "Steh auf, der Chef tut schon so, als würde er nicht auf die Uhr schauen",
            "Noch fünf Minuten und du musst wirklich erklären, warum du zu spät bist",
            "Kaffee wartet. Die Mail vom Chef auch. Leider beides"
        )
        "coffee" -> listOf("Der Kaffee trinkt sich nicht von allein. Und du bewegst dich ohne ihn auch nicht")
        "doctor" -> listOf("Zeit für den Termin. Der Arzt hasst Verspätungen mehr als du")
        "date" -> listOf("Date in einer Stunde. Duschen und frisches Hemd, nicht kompliziert machen")
        "dog" -> listOf("Der Hund schaut dich so an. Du weißt schon")
        "party" -> listOf("Party in zwei Stunden. Vielleicht schaffst du es noch… vielleicht")
        "alarm" -> listOf("Steh auf. Wirklich. Jetzt.")
        else -> listOf("Zeit für eine Erinnerung")
    }

    private fun getFrench(theme: String): List<String> = when (theme) {
        "work" -> listOf(
            "Lève-toi, le patron fait déjà semblant de ne pas regarder l’heure",
            "Encore cinq minutes et tu devras vraiment expliquer ton retard"
        )
        "coffee" -> listOf("Le café ne se boit pas tout seul. Et toi non plus sans lui")
        "doctor" -> listOf("C’est l’heure du rendez-vous. Le médecin déteste les retards plus que toi")
        "date" -> listOf("Rendez-vous dans une heure. Douche et chemise propre")
        "dog" -> listOf("Le chien te regarde comme ça. Tu sais déjà")
        "party" -> listOf("Soirée dans deux heures. Tu as peut-être encore le temps… peut-être")
        "alarm" -> listOf("Lève-toi. Vraiment. Maintenant.")
        else -> listOf("C’est l’heure du rappel")
    }

    private fun getSpanish(theme: String): List<String> = when (theme) {
        "work" -> listOf(
            "Levántate, el jefe ya finge que no mira el reloj",
            "Cinco minutos más y tendrás que explicar por qué llegas tarde"
        )
        "coffee" -> listOf("El café no se bebe solo. Y tú tampoco te mueves sin él")
        "doctor" -> listOf("Hora de la cita. Al médico no le gustan los retrasos más que a ti")
        "date" -> listOf("Cita en una hora. Ducha y camisa limpia, no lo compliques")
        "dog" -> listOf("El perro te mira así. Ya sabes")
        "party" -> listOf("Fiesta en dos horas. Quizá aún llegues a tiempo… quizá")
        "alarm" -> listOf("Levántate. De verdad. Ahora.")
        else -> listOf("Hora del recordatorio")
    }

    private fun getArabic(theme: String): List<String> = when (theme) {
        "coffee" -> listOf("حان وقت القهوة.")
        "doctor" -> listOf("حان وقت الموعد الطبي.")
        "date" -> listOf("الموعد يقترب.")
        "dog" -> listOf("الكلب ينتظر عند الباب.")
        "party" -> listOf("الحفلة بعد ساعتين.")
        "alarm" -> listOf("انهض الآن.")
        else -> listOf("حان وقت التذكير.")
    }

    private fun getJapanese(theme: String): List<String> = when (theme) {
        "coffee" -> listOf("コーヒーの時間です。")
        "doctor" -> listOf("診察の時間です。")
        "date" -> listOf("予定の時間が近づいています。")
        "dog" -> listOf("犬がドアの前で待っています。")
        "party" -> listOf("パーティーまであと2時間です。")
        "alarm" -> listOf("起きてください。")
        else -> listOf("リマインダーの時間です。")
    }
}