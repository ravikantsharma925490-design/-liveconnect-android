package com.example.i18n.packs

/**
 * East Europe regional translation packs.
 */
object EastEuropePack {
    private val Russian: Map<String, String> = mapOf(
        "app.tagline" to "Чат, видео и аудиозвонки",
        "nav.messages" to "Сообщения",
        "nav.search" to "Поиск ID",
        "nav.calls" to "Звонки",
        "nav.family" to "Семья",
        "nav.profile" to "Профиль",
        "nav.admin" to "Админ",
        "nav.notifications" to "Уведомления",
        "auth.welcome" to "Добро пожаловать в LiveConnect",
        "auth.login" to "Войти",
        "auth.signup" to "Создать аккаунт",
        "settings.title" to "Настройки",
        "settings.account" to "Аккаунт",
        "settings.security" to "Безопасность",
        "settings.language" to "Язык приложения",
        "settings.logout" to "Выйти",
        "common.save" to "Сохранить",
        "common.cancel" to "Отмена"
    )

    private val Ukrainian: Map<String, String> = mapOf(
        "nav.messages" to "Повідомлення",
        "nav.search" to "Пошук ID",
        "nav.calls" to "Дзвінки",
        "nav.family" to "Сім’я",
        "nav.profile" to "Профіль",
        "auth.login" to "Увійти",
        "settings.title" to "Налаштування",
        "settings.language" to "Мова"
    )

    private val Polish: Map<String, String> = mapOf(
        "nav.messages" to "Wiadomości",
        "nav.search" to "Szukaj ID",
        "nav.calls" to "Połączenia",
        "nav.family" to "Rodzina",
        "nav.profile" to "Profil",
        "auth.login" to "Zaloguj się",
        "settings.title" to "Ustawienia",
        "settings.language" to "Język"
    )

    private val Czech: Map<String, String> = mapOf(
        "nav.messages" to "Zprávy",
        "nav.calls" to "Hovory",
        "nav.profile" to "Profil",
        "settings.title" to "Nastavení",
        "settings.language" to "Jazyk"
    )

    private val Romanian: Map<String, String> = mapOf(
        "nav.messages" to "Mesaje",
        "nav.calls" to "Apeluri",
        "nav.profile" to "Profil",
        "settings.title" to "Setări",
        "settings.language" to "Limbă"
    )

    private val Hungarian: Map<String, String> = mapOf(
        "nav.messages" to "Üzenetek",
        "nav.calls" to "Hívások",
        "nav.profile" to "Profil",
        "settings.title" to "Beállítások",
        "settings.language" to "Nyelv"
    )

    fun forCode(baseCode: String): Map<String, String>? = when (baseCode) {
        "ru" -> Russian
        "uk" -> Ukrainian
        "pl" -> Polish
        "cs" -> Czech
        "ro" -> Romanian
        "hu" -> Hungarian
        else -> null
    }
}
