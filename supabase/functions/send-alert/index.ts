// Relays one intruder alert to the owner's verified email. Stores no address or content, only short-lived counters.
import { dbStore, ipOf, limited, mailbox, type LimitDeps, type Rule } from "../_shared/limit.ts";

const enc = new TextEncoder();
const EMAIL = /^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/;
const INSTALL = /^[A-HJ-NP-Z2-9]{10}$/;
const MAX_PHOTO_B64 = 2_000_000;

async function hmacHex(secret: string, msg: string) {
  const key = await crypto.subtle.importKey("raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", key, enc.encode(msg)));
  return Array.from(sig, (b) => b.toString(16).padStart(2, "0")).join("");
}
function same(a: string, b: string) {
  if (a.length !== b.length) return false;
  let x = 0; for (let i = 0; i < a.length; i++) x |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return x === 0;
}

const T: Record<string, { subject: string; test: string; intro: string; when: string; where: string; none: string }> = {
  en: { subject: "Hrez: someone entered the wrong code on your phone", test: "Hrez test alert: your email is set up correctly.", intro: "Someone failed to unlock your phone. Photo attached when available.", when: "Time (UTC)", where: "Last known location", none: "Location unavailable" },
  fr: { subject: "Hrez : quelqu'un a saisi un mauvais code sur votre téléphone", test: "Alerte de test Hrez : votre e-mail est bien configuré.", intro: "Quelqu'un n'a pas réussi à déverrouiller votre téléphone. Photo jointe si disponible.", when: "Heure (UTC)", where: "Dernière position connue", none: "Position indisponible" },
  ar: { subject: "Hrez: شخص أدخل رمزاً خاطئاً على هاتفك", test: "تنبيه تجريبي من Hrez: بريدك مُعدّ بشكل صحيح.", intro: "حاول شخص فتح هاتفك وفشل. الصورة مرفقة إن توفرت.", when: "الوقت (UTC)", where: "آخر موقع معروف", none: "الموقع غير متوفر" },
  es: { subject: "Hrez: alguien introdujo un código incorrecto en tu teléfono", test: "Alerta de prueba de Hrez: tu correo está bien configurado.", intro: "Alguien no consiguió desbloquear tu teléfono. Foto adjunta si está disponible.", when: "Hora (UTC)", where: "Última ubicación conocida", none: "Ubicación no disponible" },
  pt: { subject: "Hrez: alguém digitou um código errado no seu celular", test: "Alerta de teste do Hrez: seu e-mail está configurado corretamente.", intro: "Alguém não conseguiu desbloquear seu celular. Foto anexada quando disponível.", when: "Hora (UTC)", where: "Última localização conhecida", none: "Localização indisponível" },
  de: { subject: "Hrez: Jemand hat auf deinem Handy einen falschen Code eingegeben", test: "Hrez-Testalarm: Deine E-Mail ist richtig eingerichtet.", intro: "Jemand konnte dein Handy nicht entsperren. Foto im Anhang, falls vorhanden.", when: "Uhrzeit (UTC)", where: "Letzter bekannter Standort", none: "Standort nicht verfügbar" },
  it: { subject: "Hrez: qualcuno ha inserito un codice errato sul tuo telefono", test: "Avviso di prova di Hrez: la tua email è configurata correttamente.", intro: "Qualcuno non è riuscito a sbloccare il tuo telefono. Foto allegata se disponibile.", when: "Ora (UTC)", where: "Ultima posizione nota", none: "Posizione non disponibile" },
  tr: { subject: "Hrez: Biri telefonunuzda yanlış kod girdi", test: "Hrez deneme uyarısı: e-postanız doğru ayarlandı.", intro: "Biri telefonunuzun kilidini açamadı. Varsa fotoğraf ektedir.", when: "Saat (UTC)", where: "Bilinen son konum", none: "Konum yok" },
  ur: { subject: "Hrez: کسی نے آپ کے فون پر غلط کوڈ ڈالا", test: "Hrez کا ٹیسٹ الرٹ: آپ کا ای میل درست سیٹ ہے۔", intro: "کوئی آپ کا فون ان لاک نہیں کر سکا۔ دستیاب ہو تو تصویر منسلک ہے۔", when: "وقت (UTC)", where: "آخری معلوم مقام", none: "مقام دستیاب نہیں" },
  hi: { subject: "Hrez: किसी ने आपके फ़ोन पर ग़लत कोड डाला", test: "Hrez का टेस्ट अलर्ट: आपका ईमेल सही सेट है।", intro: "कोई आपका फ़ोन अनलॉक नहीं कर सका। उपलब्ध होने पर तस्वीर साथ में है।", when: "समय (UTC)", where: "पिछली ज्ञात लोकेशन", none: "लोकेशन उपलब्ध नहीं" },
  bn: { subject: "Hrez: কেউ আপনার ফোনে ভুল কোড দিয়েছে", test: "Hrez পরীক্ষামূলক সতর্কতা: আপনার ইমেইল ঠিকভাবে সেট করা আছে।", intro: "কেউ আপনার ফোন আনলক করতে পারেনি। ছবি থাকলে সংযুক্ত করা হয়েছে।", when: "সময় (UTC)", where: "সর্বশেষ জানা অবস্থান", none: "অবস্থান পাওয়া যায়নি" },
  fil: { subject: "Hrez: may naglagay ng maling code sa telepono mo", test: "Test alert ng Hrez: tama ang pagkaka-set up ng email mo.", intro: "May hindi nakapag-unlock ng telepono mo. Nakalakip ang larawan kung mayroon.", when: "Oras (UTC)", where: "Huling alam na lokasyon", none: "Walang lokasyon" },
  id: { subject: "Hrez: seseorang memasukkan kode yang salah di ponsel Anda", test: "Peringatan uji Hrez: email Anda sudah disiapkan dengan benar.", intro: "Seseorang gagal membuka kunci ponsel Anda. Foto dilampirkan jika tersedia.", when: "Waktu (UTC)", where: "Lokasi terakhir yang diketahui", none: "Lokasi tidak tersedia" },
  zh: { subject: "Hrez：有人在您的手机上输入了错误密码", test: "Hrez 测试提醒：您的邮箱已设置成功。", intro: "有人未能解锁您的手机。如有照片，已附上。", when: "时间 (UTC)", where: "最后已知位置", none: "无法获取位置" },
  ru: { subject: "Hrez: кто-то ввёл неверный код на вашем телефоне", test: "Тестовое оповещение Hrez: почта настроена правильно.", intro: "Кто-то не смог разблокировать ваш телефон. Фото приложено, если оно есть.", when: "Время (UTC)", where: "Последнее известное место", none: "Место неизвестно" },
  ja: { subject: "Hrez：スマホで間違ったコードが入力されました", test: "Hrez のテスト通知：メールは正しく設定されています。", intro: "誰かがスマホのロック解除に失敗しました。写真がある場合は添付しています。", when: "時刻 (UTC)", where: "最後に確認された場所", none: "位置情報なし" },
  ko: { subject: "Hrez: 누군가 휴대폰에 잘못된 코드를 입력했습니다", test: "Hrez 테스트 알림: 이메일이 올바르게 설정되었습니다.", intro: "누군가 휴대폰 잠금 해제에 실패했습니다. 사진이 있으면 첨부됩니다.", when: "시간 (UTC)", where: "마지막으로 확인된 위치", none: "위치 정보 없음" },
  vi: { subject: "Hrez: có người nhập sai mã trên điện thoại của bạn", test: "Cảnh báo thử của Hrez: email của bạn đã được thiết lập đúng.", intro: "Có người không mở khóa được điện thoại của bạn. Ảnh được đính kèm nếu có.", when: "Thời gian (UTC)", where: "Vị trí gần nhất đã biết", none: "Không có vị trí" },
  fa: { subject: "Hrez: کسی روی گوشی شما رمز اشتباه وارد کرد", test: "هشدار آزمایشی Hrez: ایمیل شما درست تنظیم شده است.", intro: "کسی نتوانست قفل گوشی شما را باز کند. اگر عکسی باشد پیوست شده است.", when: "زمان (UTC)", where: "آخرین مکان شناخته‌شده", none: "مکان در دسترس نیست" },
  th: { subject: "Hrez: มีคนใส่รหัสผิดในโทรศัพท์ของคุณ", test: "การแจ้งเตือนทดสอบจาก Hrez: ตั้งค่าอีเมลของคุณถูกต้องแล้ว", intro: "มีคนปลดล็อกโทรศัพท์ของคุณไม่สำเร็จ แนบรูปไว้หากมี", when: "เวลา (UTC)", where: "ตำแหน่งล่าสุดที่ทราบ", none: "ไม่มีตำแหน่ง" },
  pl: { subject: "Hrez: ktoś wpisał błędny kod w Twoim telefonie", test: "Testowy alert Hrez: Twój e-mail jest ustawiony prawidłowo.", intro: "Ktoś nie zdołał odblokować Twojego telefonu. Zdjęcie w załączniku, jeśli jest dostępne.", when: "Czas (UTC)", where: "Ostatnia znana lokalizacja", none: "Lokalizacja niedostępna" },
  nl: { subject: "Hrez: iemand heeft een verkeerde code ingevoerd op je telefoon", test: "Testmelding van Hrez: je e-mail is goed ingesteld.", intro: "Iemand kon je telefoon niet ontgrendelen. Foto bijgevoegd indien beschikbaar.", when: "Tijd (UTC)", where: "Laatst bekende locatie", none: "Locatie niet beschikbaar" },
  sw: { subject: "Hrez: mtu ameweka msimbo usio sahihi kwenye simu yako", test: "Arifa ya jaribio ya Hrez: barua pepe yako imewekwa sawasawa.", intro: "Mtu ameshindwa kufungua simu yako. Picha imeambatishwa ikiwa ipo.", when: "Saa (UTC)", where: "Mahali pa mwisho panapojulikana", none: "Mahali hapapatikani" },
};

const EXTRA_INTRO: Record<string, { restart: string; sim: string }> = {
  en: { restart: "Your phone was restarted.", sim: "The SIM card in your phone was changed or removed." },
  fr: { restart: "Votre téléphone a redémarré.", sim: "La carte SIM de votre téléphone a été changée ou retirée." },
  ar: { restart: "تمت إعادة تشغيل هاتفك.", sim: "تم تغيير أو إزالة شريحة SIM من هاتفك." },
  es: { restart: "Tu teléfono se reinició.", sim: "La tarjeta SIM de tu teléfono fue cambiada o retirada." },
  pt: { restart: "Seu celular foi reiniciado.", sim: "O chip SIM do seu celular foi trocado ou removido." },
  de: { restart: "Dein Handy wurde neu gestartet.", sim: "Die SIM-Karte in deinem Handy wurde geändert oder entfernt." },
  it: { restart: "Il tuo telefono è stato riavviato.", sim: "La scheda SIM nel tuo telefono è stata cambiata o rimossa." },
  tr: { restart: "Telefonunuz yeniden başlatıldı.", sim: "Telefonunuzdaki SIM kart değiştirildi veya çıkarıldı." },
  ur: { restart: "آپ کا فون دوبارہ شروع ہوا۔", sim: "آپ کے فون کی سم تبدیل یا نکال دی گئی۔" },
  hi: { restart: "आपका फ़ोन रीस्टार्ट हुआ।", sim: "आपके फ़ोन का SIM कार्ड बदला या हटाया गया।" },
  bn: { restart: "আপনার ফোন রিস্টার্ট হয়েছে।", sim: "আপনার ফোনের SIM কার্ড বদলানো বা খোলা হয়েছে।" },
  fil: { restart: "Nag-restart ang telepono mo.", sim: "Pinalitan o inalis ang SIM card sa telepono mo." },
  id: { restart: "Ponsel Anda telah dimulai ulang.", sim: "Kartu SIM di ponsel Anda diganti atau dilepas." },
  zh: { restart: "您的手机已重启。", sim: "您手机中的 SIM 卡已被更换或拔出。" },
  ru: { restart: "Ваш телефон был перезагружен.", sim: "SIM-карта в вашем телефоне заменена или извлечена." },
  ja: { restart: "スマホが再起動されました。", sim: "スマホの SIM カードが変更または取り外されました。" },
  ko: { restart: "휴대폰이 재부팅되었습니다.", sim: "휴대폰의 SIM 카드가 변경되거나 제거되었습니다." },
  vi: { restart: "Điện thoại của bạn đã khởi động lại.", sim: "Thẻ SIM trong điện thoại của bạn đã bị thay hoặc tháo." },
  fa: { restart: "گوشی شما مجدداً راه‌اندازی شد.", sim: "سیم‌کارت گوشی شما تغییر کرده یا خارج شده است." },
  th: { restart: "โทรศัพท์ของคุณถูกรีสตาร์ต", sim: "ซิมการ์ดในโทรศัพท์ของคุณถูกเปลี่ยนหรือถอดออก" },
  pl: { restart: "Twój telefon został uruchomiony ponownie.", sim: "Karta SIM w Twoim telefonie została zmieniona lub wyjęta." },
  nl: { restart: "Je telefoon is opnieuw opgestart.", sim: "De simkaart in je telefoon is gewijzigd of verwijderd." },
  sw: { restart: "Simu yako imeanzishwa upya.", sim: "SIM kadi kwenye simu yako imebadilishwa au kutolewa." },
};

export type Env = { HMAC_SECRET: string; BREVO_API_KEY: string; SENDER_EMAIL: string };
export type Deps = LimitDeps & { fetch: typeof fetch };
const json = (o: unknown, status = 200) => new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json" } });

export async function handle(req: Request, env: Env, d: Deps): Promise<Response> {
  if (req.method !== "POST") return json({ error: "method" }, 405);
  let b: Record<string, unknown>;
  try { b = await req.json(); } catch { return json({ error: "json" }, 400); }
  const email = String(b.email ?? "").trim().toLowerCase();
  const install = String(b.install_id ?? "");
  if (!EMAIL.test(email) || email.length > 254 || !INSTALL.test(install)) return json({ error: "input" }, 400);
  const expected = await hmacHex(env.HMAC_SECRET, `t|${email}|${install}`);
  if (!same(expected, String(b.token ?? ""))) return json({ error: "token" }, 403);

  // Limited per install and per address: one person can hold tokens for many install IDs.
  // Aliases of one inbox count together, and one network address has a daily cap, so a few verified addresses
  // cannot use up the day's mail quota and leave real alerts without room.
  const box = mailbox(email), ip = ipOf(req);
  const rules: Rule[] = [[`s:${install}`, 20, 3600], [`se:${box}`, 30, 3600], [`sd:${box}`, 40, 86400]];
  if (ip) rules.unshift([`ps:${ip}`, 60, 86400]);
  if (await limited(d, env.HMAC_SECRET, rules)) {
    return json({ error: "rate" }, 429);
  }

  const photo = typeof b.photo_b64 === "string" ? b.photo_b64 : "";
  const extraPhoto = typeof b.extra_photo_b64 === "string" ? b.extra_photo_b64 : "";
  // Only JPEG (base64 of FF D8 FF starts with /9j/), so the relay cannot be used to deliver other files.
  const validJpeg = (p: string) => p.length <= MAX_PHOTO_B64 && /^[A-Za-z0-9+/=]*$/.test(p) && (!p || p.startsWith("/9j/"));
  if (!validJpeg(photo) || !validJpeg(extraPhoto) || photo.length + extraPhoto.length > 3_000_000) return json({ error: "photo" }, 400);
  const langKey = String(b.lang) === "in" ? "id" : String(b.lang);  // older Androids call Indonesian "in"
  const tx = T[langKey] ?? T.en;
  const ex = EXTRA_INTRO[langKey] ?? EXTRA_INTRO.en;
  const kind = b.kind === "restart" || b.kind === "sim" ? b.kind : "alert";
  const intro = kind === "restart" ? ex.restart : kind === "sim" ? ex.sim : tx.intro;
  const subject = kind === "alert" ? tx.subject : `Hrez: ${intro}`;
  const lat = Number(b.lat), lng = Number(b.lng);
  const hasLoc = Number.isFinite(lat) && Number.isFinite(lng) && lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180 && b.lat != null && b.lng != null;
  const secs = Number(b.ts);
  const ts = secs > 0 && secs < 1e11 ? new Date(secs * 1000).toISOString().replace("T", " ").slice(0, 19) : "";
  const lines = b.test === true
    ? [tx.test]
    : [intro, `${tx.when}: ${ts}`, hasLoc ? `${tx.where}: https://maps.google.com/?q=${lat},${lng}` : tx.none];
  const payload: Record<string, unknown> = {
    sender: { name: "Hrez", email: env.SENDER_EMAIL }, to: [{ email }], subject, textContent: lines.join("\n\n"),
  };
  const attachments: Array<{ name: string; content: string }> = [];
  if (photo) attachments.push({ name: "intruder.jpg", content: photo });
  if (extraPhoto) attachments.push({ name: "surroundings.jpg", content: extraPhoto });
  if (attachments.length) payload.attachment = attachments;
  const r = await d.fetch("https://api.brevo.com/v3/smtp/email", {
    method: "POST", headers: { "api-key": env.BREVO_API_KEY, "content-type": "application/json", accept: "application/json" }, body: JSON.stringify(payload),
  });
  return r.ok ? json({ ok: true }) : json({ error: "mail" }, 502);
}

// deno-lint-ignore no-explicit-any
const D = (globalThis as any).Deno;
if (D) {
  const hits = new Map<string, number[]>();
  D.serve((req: Request) =>
    handle(req, { HMAC_SECRET: D.env.get("HMAC_SECRET")!, BREVO_API_KEY: D.env.get("BREVO_API_KEY")!, SENDER_EMAIL: D.env.get("SENDER_EMAIL")! }, { now: Date.now, fetch, hits, store: dbStore((n) => D.env.get(n)) }));
}
