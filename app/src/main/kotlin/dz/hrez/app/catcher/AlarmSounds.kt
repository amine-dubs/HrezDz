package dz.hrez.app.catcher

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import dz.hrez.app.R
import java.io.File

/** The sounds a user can pick for the thief alarm. Spoken clips are a siren around shouted words. Made by tools/make-alarms.py. */
object AlarmSounds {
    const val CUSTOM = "custom"
    enum class Group(@StringRes val label: Int) { ARABIC(R.string.snd_g_arabic), OTHER(R.string.snd_g_other), SIREN(R.string.snd_g_siren) }

    /** [words] is what the voice shouts, shown as it is in every language. */
    data class Sound(val id: String, val group: Group, @StringRes val label: Int, @RawRes val raw: Int, val words: String = "")

    val builtIn = listOf(
        Sound("saudi", Group.ARABIC, R.string.snd_saudi, R.raw.alarm_saudi, "حرامي! امسكوه! هذا مو جوّاله!"),
        Sound("saudi_f", Group.ARABIC, R.string.snd_saudi_f, R.raw.alarm_saudi_f, "حرامي! امسكوه! هذا مو جوّاله!"),
        Sound("emirati", Group.ARABIC, R.string.snd_emirati, R.raw.alarm_emirati, "حرامي! زخّوه! هذا مب تيلفونه!"),
        Sound("kuwaiti", Group.ARABIC, R.string.snd_kuwaiti, R.raw.alarm_kuwaiti, "حرامي! صيدوه! هذا مو تلفونه!"),
        Sound("fusha", Group.ARABIC, R.string.snd_fusha, R.raw.alarm_fusha, "سارق! أوقفوا السارق! هذا الهاتف ليس له!"),
        Sound("fusha_f", Group.ARABIC, R.string.snd_fusha_f, R.raw.alarm_fusha_f, "سارق! أوقفوا السارق! هذا الهاتف ليس له!"),
        Sound("egyptian", Group.ARABIC, R.string.snd_egyptian, R.raw.alarm_egyptian, "حرامي! امسك حرامي! ده مش تليفونه!"),
        Sound("levantine", Group.ARABIC, R.string.snd_levantine, R.raw.alarm_levantine, "حرامي! امسكوه! هاد مو تلفونه!"),
        Sound("iraqi", Group.ARABIC, R.string.snd_iraqi, R.raw.alarm_iraqi, "حرامي! الزموه! هذا مو تلفونه!"),
        Sound("moroccan", Group.ARABIC, R.string.snd_moroccan, R.raw.alarm_moroccan, "شفّار! شدّوه! هادا ماشي تيليفونو!"),
        Sound("algerian", Group.ARABIC, R.string.snd_algerian, R.raw.alarm_algerian, "احرز! سرّاق! حكموه! هذا ماشي تيليفونو!"),
        Sound("tunisian", Group.ARABIC, R.string.snd_tunisian, R.raw.alarm_tunisian, "سارق! شدّوه! هذا موش تليفونو!"),
        Sound("en", Group.OTHER, R.string.snd_en, R.raw.alarm_en, "Thief! Stop him! That is not his phone!"),
        Sound("fr", Group.OTHER, R.string.snd_fr, R.raw.alarm_fr, "Au voleur ! Arrêtez-le ! Ce n'est pas son téléphone !"),
        Sound("es", Group.OTHER, R.string.snd_es, R.raw.alarm_es, "¡Al ladrón! ¡Deténganlo! ¡Ese no es su teléfono!"),
        Sound("pt", Group.OTHER, R.string.snd_pt, R.raw.alarm_pt, "Pega ladrão! Segurem ele! Esse telefone não é dele!"),
        Sound("de", Group.OTHER, R.string.snd_de, R.raw.alarm_de, "Haltet den Dieb! Das ist nicht sein Handy!"),
        Sound("it", Group.OTHER, R.string.snd_it, R.raw.alarm_it, "Al ladro! Fermatelo! Quello non è il suo telefono!"),
        Sound("tr", Group.OTHER, R.string.snd_tr, R.raw.alarm_tr, "Hırsız var! Yakalayın! Bu onun telefonu değil!"),
        Sound("ur", Group.OTHER, R.string.snd_ur, R.raw.alarm_ur, "چور! پکڑو اسے! یہ اس کا فون نہیں ہے!"),
        Sound("hi", Group.OTHER, R.string.snd_hi, R.raw.alarm_hi, "चोर! पकड़ो उसे! यह उसका फ़ोन नहीं है!"),
        Sound("bn", Group.OTHER, R.string.snd_bn, R.raw.alarm_bn, "চোর! ধরো ওকে! এটা ওর ফোন না!"),
        Sound("fil", Group.OTHER, R.string.snd_fil, R.raw.alarm_fil, "Magnanakaw! Hulihin niyo siya! Hindi kanya ang teleponong iyan!"),
        Sound("id", Group.OTHER, R.string.snd_id, R.raw.alarm_id, "Maling! Tangkap dia! Itu bukan HP-nya!"),
        Sound("zh", Group.OTHER, R.string.snd_zh, R.raw.alarm_zh, "抓小偷！拦住他！那不是他的手机！"),
        Sound("ru", Group.OTHER, R.string.snd_ru, R.raw.alarm_ru, "Вор! Держите вора! Это не его телефон!"),
        Sound("ja", Group.OTHER, R.string.snd_ja, R.raw.alarm_ja, "泥棒！捕まえて！それは彼のスマホじゃない！"),
        Sound("ko", Group.OTHER, R.string.snd_ko, R.raw.alarm_ko, "도둑이야! 잡아요! 저 사람 휴대폰이 아니에요!"),
        Sound("vi", Group.OTHER, R.string.snd_vi, R.raw.alarm_vi, "Cướp! Bắt lấy nó! Đó không phải điện thoại của nó!"),
        Sound("fa", Group.OTHER, R.string.snd_fa, R.raw.alarm_fa, "دزد! بگیریدش! این گوشی مال او نیست!"),
        Sound("th", Group.OTHER, R.string.snd_th, R.raw.alarm_th, "ขโมย! จับมันไว้! นั่นไม่ใช่โทรศัพท์ของเขา!"),
        Sound("pl", Group.OTHER, R.string.snd_pl, R.raw.alarm_pl, "Złodziej! Łapcie go! To nie jego telefon!"),
        Sound("nl", Group.OTHER, R.string.snd_nl, R.raw.alarm_nl, "Houd de dief! Pak hem! Dat is niet zijn telefoon!"),
        Sound("sw", Group.OTHER, R.string.snd_sw, R.raw.alarm_sw, "Mwizi! Mkamateni! Hiyo si simu yake!"),
        Sound("siren", Group.SIREN, R.string.snd_siren, R.raw.alarm_siren),
        Sound("yelp", Group.SIREN, R.string.snd_yelp, R.raw.alarm_yelp),
        Sound("car", Group.SIREN, R.string.snd_car, R.raw.alarm_car),
        Sound("hilo", Group.SIREN, R.string.snd_hilo, R.raw.alarm_hilo),
        Sound("beeps", Group.SIREN, R.string.snd_beeps, R.raw.alarm_beeps),
    )

    /** Which voice the people of each country understand best. Countries whose language has no voice are left out. */
    private val voices: Map<String, String> = mapOf(
        "saudi" to "SA", "emirati" to "AE OM", "kuwaiti" to "KW QA BH", "egyptian" to "EG SD", "levantine" to "SY LB JO PS", "iraqi" to "IQ",
        "moroccan" to "MA", "algerian" to "DZ", "tunisian" to "TN", "fusha" to "YE LY MR EH DJ KM TD",
        "en" to "US GB IE CA AU NZ NG GH UG ZA ZM ZW BW NA LR SL GM MW LS SZ SS SG JM TT BB BS BZ GY AG DM GD KN LC VC AI BM KY MS TC VG VI " +
            "GU AS MP FJ PG SB VU WS TO TV KI NR FM MH PW CK NU TK NF CC CX PN FK GI GG JE IM SH",
        "fr" to "FR BE LU MC SN CI ML BF NE BJ TG CM CD CG GA CF GN MG HT BI MU SC RE GP MQ GF YT NC PF WF PM MF BL",
        "es" to "ES MX AR CO CL PE VE EC BO PY UY CU DO GT HN SV NI CR PA PR GQ",
        "pt" to "PT BR AO MZ CV GW ST TL", "de" to "DE AT CH LI", "it" to "IT SM VA", "tr" to "TR", "ur" to "PK", "hi" to "IN", "bn" to "BD",
        "fil" to "PH", "id" to "ID MY BN", "zh" to "CN TW HK MO", "ru" to "RU BY KZ KG TJ UZ TM",
        "ja" to "JP", "ko" to "KR KP", "vi" to "VN", "fa" to "IR AF", "th" to "TH", "pl" to "PL", "nl" to "NL SR AW CW SX BQ", "sw" to "TZ KE",
    ).flatMap { (voice, countries) -> countries.split(" ").map { it to voice } }.toMap()

    /** Until the owner picks a sound: the voice people around the phone understand, else the phone's language, else English. */
    fun suggested(country: String, language: String): String = voices[country] ?: when (language) {
        "ar" -> "fusha"
        "in", "ms" -> "id"
        "tl" -> "fil"
        else -> builtIn.firstOrNull { it.group == Group.OTHER && it.id == language }?.id ?: "en"
    }

    /** True when the Arabic accents come first in the list: the app is in Arabic, or the voice for this country is an Arabic one. */
    fun arabicFirst(language: String, suggested: String) = language == "ar" || find(suggested)?.group == Group.ARABIC

    /** Sounds of earlier versions, so a saved choice still plays something close to it. */
    private val renamed = mapOf("ar_thief" to "fusha", "ar_f" to "fusha_f", "ar_haramy" to "saudi", "ar_sarraq" to "algerian")

    /** The id to use for a saved choice, or null if there is none or it no longer exists. */
    fun known(id: String?): String? {
        val now = renamed[id] ?: id
        return now?.takeIf { it == CUSTOM || builtIn.any { s -> s.id == it } }
    }

    fun find(id: String): Sound? = builtIn.firstOrNull { it.id == id }
    fun customFile(c: Context) = File(c.filesDir, "alarm_custom")
    fun hasCustom(c: Context) = customFile(c).let { it.exists() && it.length() > 0 }
    fun raw(id: String): Int = find(id)?.raw ?: R.raw.alarm_fusha

    private const val MAX_BYTES = 4L * 1024 * 1024
    private const val MAX_MS = 60_000

    /** Copies the chosen audio into private storage and checks that it plays. Returns false (and keeps nothing) if not. */
    fun importCustom(c: Context, uri: Uri): Boolean {
        val tmp = File(c.filesDir, "alarm_custom.tmp")
        return try {
            c.contentResolver.openInputStream(uri)!!.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(16 * 1024); var total = 0L
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        total += n; if (total > MAX_BYTES) error("too big")
                        out.write(buf, 0, n)
                    }
                }
            }
            val mp = MediaPlayer()
            val ms = try { mp.setDataSource(tmp.path); mp.prepare(); mp.duration } finally { mp.release() }
            if (ms !in 300..MAX_MS) error("length")
            tmp.copyTo(customFile(c), overwrite = true)
            true
        } catch (e: Exception) {
            false
        } finally {
            tmp.delete()
        }
    }
}
