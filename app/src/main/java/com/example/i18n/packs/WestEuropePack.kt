package com.example.i18n.packs

/**
 * West Europe regional translation packs.
 */
object WestEuropePack {
    private val Spanish: Map<String, String> = mapOf(
        "app.tagline" to "Chat, video y llamadas de audio",
        "nav.messages" to "Mensajes",
        "nav.search" to "Buscar ID",
        "nav.calls" to "Llamadas",
        "nav.family" to "Familia",
        "nav.profile" to "Perfil",
        "nav.admin" to "Admin",
        "nav.notifications" to "Notificaciones",
        "auth.welcome" to "Bienvenido a LiveConnect",
        "auth.login" to "Iniciar sesión",
        "auth.signup" to "Crear cuenta",
        "auth.continue_google" to "Continuar con Google",
        "settings.title" to "Configuración",
        "settings.account" to "Cuenta",
        "settings.security" to "Seguridad",
        "settings.privacy" to "Privacidad",
        "settings.language" to "Idioma de la app",
        "settings.logout" to "Cerrar sesión",
        "common.save" to "Guardar",
        "common.cancel" to "Cancelar",
        "common.dark_mode" to "Modo oscuro",
        "common.light_mode" to "Modo claro"
    )

    private val French: Map<String, String> = mapOf(
        "app.tagline" to "Chat, appels vidéo et audio",
        "nav.messages" to "Messages",
        "nav.search" to "Chercher ID",
        "nav.calls" to "Appels",
        "nav.family" to "Famille",
        "nav.profile" to "Profil",
        "nav.admin" to "Admin",
        "nav.notifications" to "Notifications",
        "auth.welcome" to "Bienvenue sur LiveConnect",
        "auth.login" to "Connexion",
        "auth.signup" to "Créer un compte",
        "auth.continue_google" to "Continuer avec Google",
        "settings.title" to "Paramètres",
        "settings.account" to "Compte",
        "settings.security" to "Sécurité",
        "settings.language" to "Langue",
        "settings.logout" to "Déconnexion",
        "common.save" to "Enregistrer",
        "common.cancel" to "Annuler"
    )

    private val German: Map<String, String> = mapOf(
        "app.tagline" to "Chat, Video- & Audioanrufe",
        "nav.messages" to "Nachrichten",
        "nav.search" to "ID suchen",
        "nav.calls" to "Anrufe",
        "nav.family" to "Familie",
        "nav.profile" to "Profil",
        "nav.notifications" to "Benachrichtigungen",
        "auth.login" to "Anmelden",
        "auth.signup" to "Konto erstellen",
        "settings.title" to "Einstellungen",
        "settings.language" to "Sprache",
        "settings.logout" to "Abmelden",
        "common.save" to "Speichern",
        "common.cancel" to "Abbrechen"
    )

    private val Italian: Map<String, String> = mapOf(
        "nav.messages" to "Messaggi",
        "nav.search" to "Cerca ID",
        "nav.calls" to "Chiamate",
        "nav.family" to "Famiglia",
        "nav.profile" to "Profilo",
        "auth.login" to "Accedi",
        "auth.signup" to "Crea account",
        "settings.title" to "Impostazioni",
        "settings.language" to "Lingua",
        "settings.logout" to "Esci"
    )

    private val Portuguese: Map<String, String> = mapOf(
        "nav.messages" to "Mensagens",
        "nav.search" to "Buscar ID",
        "nav.calls" to "Chamadas",
        "nav.family" to "Família",
        "nav.profile" to "Perfil",
        "nav.notifications" to "Notificações",
        "auth.login" to "Entrar",
        "auth.signup" to "Criar conta",
        "settings.title" to "Configurações",
        "settings.language" to "Idioma",
        "settings.logout" to "Sair"
    )

    private val Dutch: Map<String, String> = mapOf(
        "nav.messages" to "Berichten",
        "nav.search" to "ID zoeken",
        "nav.calls" to "Oproepen",
        "nav.family" to "Familie",
        "nav.profile" to "Profiel",
        "settings.title" to "Instellingen",
        "settings.language" to "Taal"
    )

    private val Swedish: Map<String, String> = mapOf(
        "nav.messages" to "Meddelanden",
        "nav.calls" to "Samtal",
        "nav.family" to "Familj",
        "nav.profile" to "Profil",
        "settings.title" to "Inställningar",
        "settings.language" to "Språk"
    )

    private val Greek: Map<String, String> = mapOf(
        "nav.messages" to "Μηνύματα",
        "nav.calls" to "Κλήσεις",
        "nav.family" to "Οικογένεια",
        "nav.profile" to "Προφίλ",
        "settings.title" to "Ρυθμίσεις",
        "settings.language" to "Γλώσσα"
    )

    fun forCode(baseCode: String): Map<String, String>? = when (baseCode) {
        "es" -> Spanish
        "fr" -> French
        "de" -> German
        "it" -> Italian
        "pt" -> Portuguese
        "nl" -> Dutch
        "sv" -> Swedish
        "el" -> Greek
        else -> null
    }
}
