package dz.hrez.app.data

import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale

/** The country the phone is in, used to suggest an alarm accent and to show the right police numbers. */
object Country {
    enum class Force { POLICE, GENDARMERIE, NATIONAL_GUARD }

    /**
     * Police numbers, or the general emergency number where the police share it. Each one was given by at least two of three
     * sources in December 2026: the UK government's travel advice, Wikipedia and Google's libphonenumber. Countries
     * where the sources disagree are left out, and the app shows the general 112 advice for them. Turkmenistan's 002 is 02 as dialled
     * from a mobile phone.
     */
    val police: Map<String, List<Pair<String, Force>>> = (
        "AD:110 AE:999 AF:119 AG:999/911 AI:911 AL:129/112 AM:911/102 AO:113 AR:911 AS:911 AT:133/112 AU:000 AW:100/911 AX:112 " +
        "AZ:102/112 BA:122 BB:211 BD:999 BE:101/112 BF:17 BG:112/166 BH:999 BI:117/112 BJ:117 BL:17/112 BM:911 BN:993 BO:110 BQ:911 " +
        "BR:190 BS:911/919 BT:113 BW:999 BY:102 BZ:911/90 CA:911 CF:117 CG:117 CH:117/112 CI:110/111 CK:999 CL:133 CM:117 CN:110 " +
        "CO:123 CR:911 CU:106 CV:132 CW:911 CX:000 CY:112/199 CZ:158/112 DE:110 DJ:17 DK:112 DM:999 DO:911 EC:911 EE:112 EG:122 EH:150 " +
        "ER:113 ES:112 ET:911 FI:112 FJ:911/917 FK:999 FM:911 FO:112 FR:17/112 GA:1730 GB:999/112 GD:911 GE:112 GF:17/112 GG:112/999 " +
        "GH:112/191 GI:999/112 GL:112 GM:117 GP:17/112 GR:100/112 GT:110 GU:911 GW:117 GY:911 HK:999 HN:911 HR:192/112 HT:114/122 " +
        "HU:107/112 ID:110/112 IE:112/999 IM:999 IN:112 IQ:911/104 IR:110 IS:112 IT:112 JE:112/999 JM:119 JO:911 JP:110 " +
        "KE:999/112 KG:102 KH:117 KI:192 KM:17 KN:911 KR:112 KW:112 KY:911 KZ:102/112 LA:191 LB:112 LC:911/999 LI:117 LK:119/118 " +
        "LR:911 LS:112 LT:112 LU:113/112 LV:110/112 MC:17/112 MD:112 ME:122/112 MF:17/112 MG:117/17 MH:911 MK:192/112 ML:17 MM:199 " +
        "MN:102 MO:999 MP:911 MQ:17/112 MR:117 MS:911/999 MT:112 MU:999/112 MV:119 MW:997/990 MX:911 MY:999 MZ:119 NA:10111 NC:17 " +
        "NE:17 NG:112 NI:118 NL:112 NO:112 NP:100 NR:110 NZ:111 OM:9999 PA:911 PE:105 PF:17 PG:112 PH:911 PK:15 PL:997/112 PM:17/112 " +
        "PR:911 PS:100 PT:112 PW:911 PY:911 QA:999 RE:17/112 RO:112 RS:192/112 RU:102/112 RW:112 SA:911 SB:999 SC:999 SD:999 SE:112 " +
        "SG:999 SH:999 SI:113 SK:158/112 SL:019 SM:113/112 SN:17 SO:888 SR:115 SS:999 ST:112 SV:911 SX:911 SY:112 SZ:999 TC:911 TD:17 " +
        "TG:117/177 TH:191 TJ:102/112 TL:112 TM:002 TO:911/922 TR:112 TT:999 TV:911 TW:110 TZ:112 UA:102 UG:999 US:911 UY:911 UZ:102 " +
        "VA:112 VC:911/999 VE:911/171 VG:911/999 VI:911 VN:113 VU:111 WF:15 WS:911 XK:192/112 YE:194 YT:17/112 ZA:10111 ZM:991/999 " +
        "ZW:112/999"
        ).split(" ").associate { e -> e.substringBefore(":") to e.substringAfter(":").split("/").map { it to Force.POLICE } } + mapOf(
        "DZ" to listOf("1548" to Force.POLICE, "17" to Force.POLICE, "1055" to Force.GENDARMERIE),
        "MA" to listOf("190" to Force.POLICE, "19" to Force.POLICE, "177" to Force.GENDARMERIE),
        "TN" to listOf("197" to Force.POLICE, "193" to Force.NATIONAL_GUARD),
    )

    /** The countries and territories offered in the list. */
    val all: List<String> = Locale.getISOCountries().toList() - setOf("AQ", "BV", "GS", "HM", "IL", "IO", "TF", "UM") + "XK"

    /** [all] with names in the given language, in alphabetical order. Arabic names are ordered without their "ال". */
    fun sorted(locale: Locale): List<Pair<String, String>> {
        val order = java.text.Collator.getInstance(locale)
        return all.distinct().map { it to name(it, locale) }.sortedWith { a, b -> order.compare(a.second.removePrefix("ال"), b.second.removePrefix("ال")) }
    }

    /** For searching: lower case, without accents, hamza or vowel marks. */
    fun plain(s: String): String =
        java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).trim()

    /** The owner's own choice, else the mobile network, the SIM, then the phone's region. Upper case, or "" if unknown. */
    fun of(c: Context): String = Prefs.country(c).ifEmpty { detect(c) }

    fun detect(c: Context): String {
        val tm = c.getSystemService(TelephonyManager::class.java)
        return first(
            runCatching { tm?.networkCountryIso }.getOrNull(),
            runCatching { tm?.simCountryIso }.getOrNull(),
            android.content.res.Resources.getSystem().configuration.locales[0]?.country,
        )
    }

    /** Palestinian networks use mobile country code 425, which Android reports as "il". Police there are on 100 either way. */
    fun first(vararg codes: String?): String =
        codes.firstOrNull { it != null && it.length == 2 }?.uppercase(Locale.ROOT)?.let { if (it == "IL") "PS" else it } ?: ""

    fun name(code: String, locale: Locale): String = Locale("", code).getDisplayCountry(locale)
}
