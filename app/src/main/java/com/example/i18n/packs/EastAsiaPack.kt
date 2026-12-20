package com.example.i18n.packs

/**
 * East & Southeast Asia regional translation packs.
 */
object EastAsiaPack {
    private val ChineseSimplified: Map<String, String> = mapOf(
        "app.tagline" to "即时聊天、视频与语音通话",
        "nav.messages" to "消息",
        "nav.search" to "搜索 ID",
        "nav.calls" to "通话",
        "nav.family" to "家庭",
        "nav.profile" to "我的",
        "nav.admin" to "管理",
        "nav.notifications" to "通知",
        "auth.welcome" to "欢迎使用 LiveConnect",
        "auth.login" to "登录",
        "auth.signup" to "创建账号",
        "auth.continue_google" to "使用 Google 继续",
        "settings.title" to "设置",
        "settings.account" to "账号",
        "settings.security" to "安全",
        "settings.privacy" to "隐私",
        "settings.language" to "应用语言",
        "settings.logout" to "退出登录",
        "common.save" to "保存",
        "common.cancel" to "取消"
    )

    private val ChineseTraditional: Map<String, String> = mapOf(
        "nav.messages" to "訊息",
        "nav.search" to "搜尋 ID",
        "nav.calls" to "通話",
        "nav.family" to "家庭",
        "nav.profile" to "個人檔案",
        "nav.notifications" to "通知",
        "auth.login" to "登入",
        "auth.signup" to "建立帳號",
        "settings.title" to "設定",
        "settings.language" to "語言",
        "settings.logout" to "登出"
    )

    private val Japanese: Map<String, String> = mapOf(
        "app.tagline" to "チャット・ビデオ・音声通話",
        "nav.messages" to "メッセージ",
        "nav.search" to "ID 検索",
        "nav.calls" to "通話",
        "nav.family" to "ファミリー",
        "nav.profile" to "プロフィール",
        "nav.admin" to "管理",
        "nav.notifications" to "通知",
        "auth.welcome" to "LiveConnect へようこそ",
        "auth.login" to "ログイン",
        "auth.signup" to "アカウント作成",
        "auth.continue_google" to "Google で続ける",
        "settings.title" to "設定",
        "settings.account" to "アカウント",
        "settings.security" to "セキュリティ",
        "settings.language" to "言語",
        "settings.logout" to "ログアウト",
        "common.save" to "保存",
        "common.cancel" to "キャンセル"
    )

    private val Korean: Map<String, String> = mapOf(
        "app.tagline" to "채팅, 영상 및 음성 통화",
        "nav.messages" to "메시지",
        "nav.search" to "ID 검색",
        "nav.calls" to "통화",
        "nav.family" to "가족",
        "nav.profile" to "프로필",
        "nav.admin" to "관리",
        "nav.notifications" to "알림",
        "auth.welcome" to "LiveConnect에 오신 것을 환영합니다",
        "auth.login" to "로그인",
        "auth.signup" to "계정 만들기",
        "settings.title" to "설정",
        "settings.language" to "언어",
        "settings.logout" to "로그아웃",
        "common.save" to "저장",
        "common.cancel" to "취소"
    )

    private val Vietnamese: Map<String, String> = mapOf(
        "nav.messages" to "Tin nhắn",
        "nav.search" to "Tìm ID",
        "nav.calls" to "Cuộc gọi",
        "nav.family" to "Gia đình",
        "nav.profile" to "Hồ sơ",
        "auth.login" to "Đăng nhập",
        "auth.signup" to "Tạo tài khoản",
        "settings.title" to "Cài đặt",
        "settings.language" to "Ngôn ngữ",
        "settings.logout" to "Đăng xuất"
    )

    private val Thai: Map<String, String> = mapOf(
        "nav.messages" to "ข้อความ",
        "nav.search" to "ค้นหา ID",
        "nav.calls" to "การโทร",
        "nav.family" to "ครอบครัว",
        "nav.profile" to "โปรไฟล์",
        "auth.login" to "เข้าสู่ระบบ",
        "settings.title" to "การตั้งค่า",
        "settings.language" to "ภาษา"
    )

    private val Indonesian: Map<String, String> = mapOf(
        "nav.messages" to "Pesan",
        "nav.search" to "Cari ID",
        "nav.calls" to "Panggilan",
        "nav.family" to "Keluarga",
        "nav.profile" to "Profil",
        "nav.notifications" to "Notifikasi",
        "auth.login" to "Masuk",
        "auth.signup" to "Buat Akun",
        "settings.title" to "Pengaturan",
        "settings.language" to "Bahasa Aplikasi",
        "settings.logout" to "Keluar"
    )

    private val Malay: Map<String, String> = mapOf(
        "nav.messages" to "Mesej",
        "nav.search" to "Cari ID",
        "nav.calls" to "Panggilan",
        "nav.family" to "Keluarga",
        "nav.profile" to "Profil",
        "auth.login" to "Log Masuk",
        "settings.title" to "Tetapan",
        "settings.language" to "Bahasa"
    )

    private val Filipino: Map<String, String> = mapOf(
        "nav.messages" to "Mga Mensahe",
        "nav.search" to "Maghanap ng ID",
        "nav.calls" to "Mga Tawag",
        "nav.family" to "Pamilya",
        "nav.profile" to "Profile",
        "auth.login" to "Mag-log in",
        "settings.title" to "Mga Setting",
        "settings.language" to "Wika"
    )

    fun forCode(fullCode: String, baseCode: String): Map<String, String>? = when {
        fullCode.equals("zh-tw", ignoreCase = true) -> ChineseTraditional
        baseCode == "zh" -> ChineseSimplified
        baseCode == "ja" -> Japanese
        baseCode == "ko" -> Korean
        baseCode == "vi" -> Vietnamese
        baseCode == "th" -> Thai
        baseCode == "id" -> Indonesian
        baseCode == "ms" -> Malay
        baseCode == "tl" -> Filipino
        else -> null
    }
}
