# Siyah Sancak

Android için yerel-öncelikli yayın oynatıcı. Uygulama içerik barındırmaz; kaynak
kullanıcı tarafından girilir:

- **Xtream Codes** (sunucu, kullanıcı adı, şifre)
- **M3U / M3U8** bağlantısı
- **Stalker Portal** (MAC)

Uygulama ücretsizdir: ödeme, hesap, reklam, analitik ve sunucu yok. Bir defa
kurulur, her özelliği açıktır.

Aynı gövdeden iki uygulama çıkar, yan yana kurulur:

| Uygulama | Paket | Ad | Arayüz |
|---|---|---|---|
| Telefon/tablet | `com.siyahsancak.player` | Siyah Sancak | Dokunma, ≥48 dp, GitHub sürümü |
| TV (yayınlanmıyor) | `dev.anon.novatv` | Yayın | Kumanda (D-pad), Leanback |

## Özellikler

- Canlı TV, gruplar, nöbet listesi (favoriler), arşiv; kumandayla kanal geçişi
  (TV) ve 2,5 sn kanal bandı.
- Rehber (EPG): TV'de ızgara, telefonda "şimdi/sıradaki" listesi + detay.
  M3U listeleri rehber adresini başlıkta (`url-tvg`) bildirirse ve kullanıcı
  EPG alanını boş bıraktıysa adres otomatik olarak kaynak kaydına işlenir.
- Film/dizi kütüphanesi, arama, kayıtlar, çoklu ekran (telefon 2, TV 4 kutu).
- Karakter profilleri: her profilin kendi PIN'i ve yaş sınırı vardır; +18
  içerik sınırı düşük profilde hiç görünmez. Ebeveyn kilidi her sürümde ücretsizdir.
- Kaynak başına özel `User-Agent` ve `Referer` (bazı paneller varsayılanı kabul etmez).
- Yedek al / geri yükle — yalnız görünüm ve kadro bilgisi; kaynaklar taşınmaz.
- Uygulama içi güncelleme: GitHub sürümlerini denetler, APK'yı SHA-256 ile
  doğrular ve sistem kurulum ekranına verir. Sessiz kurulum yoktur.

## Derleme

```bash
# Java 21 gerekir
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew \
  :mobile:assembleRelease :app:assembleRelease
```

Çıktılar:

- `mobile/build/outputs/apk/release/mobile-release.apk` — telefon/tablet
- `app/build/outputs/apk/release/app-release.apk` — TV, yan yükleme

Telefon sürümünde R8 ve kaynak küçültme açıktır (`mobile/proguard-rules.pro`):
APK yan yüklemeye gittiği için boyut ilk izlenimdir — 14,6 MB yerine ~3,9 MB.
TV derlemesi küçültülmez; dağıtımı yoktur.

Çeşni yoktur; tek dağıtım kanalı bu deponun GitHub sürümleridir. Release imzası
`keystore.properties` varsa uygulanır (bkz. `keystore.properties.example`, anahtar
üretimi `tools/make-keystore.sh`). Dosya yoksa APK imzasız derlenir ve kurulum
ekranı kabul etmez.

## Yayınlama

```bash
mkdir -p ~/Downloads/siyah-sancak
cp mobile/build/outputs/apk/release/mobile-release.apk \
   ~/Downloads/siyah-sancak/SiyahSancak-1.0.apk
cp app/build/outputs/apk/release/app-release.apk \
   ~/Downloads/siyah-sancak/SiyahSancak-1.0-tv.apk
cd ~/Downloads/siyah-sancak
sha256sum SiyahSancak-1.0.apk SiyahSancak-1.0-tv.apk > SHA256SUMS.txt

gh release create v1.0 \
  ~/Downloads/siyah-sancak/SiyahSancak-1.0.apk \
  ~/Downloads/siyah-sancak/SiyahSancak-1.0-tv.apk \
  ~/Downloads/siyah-sancak/SHA256SUMS.txt \
  --title "Siyah Sancak 1.0" --notes-file NOTES.md
```

GitHub sürümüne hepsi birlikte konur. `SHA256SUMS.txt` uygulama içindeki indirme
doğrulmasının okuduğu dosyadır: indirme, satırında adı ve sağlama değeri olarak
bulunursa kurulur. Mobil paketin adı sabittir (`SiyahSancak-<sürüm>.apk` — bkz.
`core/update/ReleaseJson.kt`); TV paketi aynı sürümün ikinci dosyasıdır ve TV
uygulaması kendi güncellemesini denetlemez. Denetim adresi
`SamulVanunu/siyah-sancak` deposunun `latest` sürümüdür: depo yeniden
adlandırılmadan uygulama güncelleme bulamaz. İndirme bağlantısı uygulama içinden
açılmaz, tarayıcıya verilir; kurulum onayı her zaman cihazda kalır.

## Test

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew test
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :mobile:lintVitalRelease
```

Oynatıcının cihaz testi gerçek bir akış ister; adres verilmezse test atlanır:

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :core:player:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.hlsUrl="http://<kaynak>/index.m3u8"
```

Sahte panel/fixture deposu kaldırıldı: cihaz turları gerçek kaynak bilgisiyle
yapılır. Depoda hiçbir kaynak adresi, kullanıcı adı veya parola bulunmaz.

## Modüller

| Modül | İçerik |
|---|---|
| `mobile` | Telefon kabuğu: `MobileMainActivity`, `MobileNavHost`, güncelleme akışı |
| `app` | TV kabuğu: `MainActivity`, `NovaNavHost`, Leanback manifesti |
| `app-common` | Ortak rotalar, Room, senkron, oynatma, kayıt, yedek, grafik |
| `core/*` | Veri, kaynak istemcileri (Xtream/M3U/Stalker), ayarlar, EPG, güncelleme |
| `feature/*` | Canlı, EPG, kütüphane, oynatıcı, kayıt, çoklu ekran, ayarlar |
| `ui` | `NovaWindow` (Compact/Medium/Expanded), `NovaScaffold`, tema, bileşenler |

Pencere sınıfı genişliğe göredir. Mobil kabuk en fazla `Medium`'da kalır: TV
gödeleri tv-material `ClickableSurface` kullanır ve yalnız kumanda Enter'ını
işler. `Expanded` televizyonun düzenidir.

## Gizlilik

Kimlik bilgileri ve şifre taşıyan liste adresleri cihazda şifreli depoda tutulur;
günlüklere ve yedeğe yazılmaz. Paneller çoğunlukla düz HTTP olduğu için cleartext
açıktan izin verilir (`network_security_config`); kimlik bilgileri yalnız
kullanıcının girdiği adrese gider. Uygulama hiçbir yere telemetri göndermez.

## Simgeler

- Telefon: `mobile/src/main/res/drawable/ic_sancak_*.xml` (adaptive) ve PNG
  katmanları `python3 tools/brand/make_mobile_icons.py` ile üretilir.
- TV: `python3 tools/brand/make_icons.py`.

## Bilinen sınırlar

- Tablette 1066 dp (3 sütun, tam sayfa detay) düzeni cihazda turlanmadı.
- Mobil güncelleme yalnız aynı anahtarla imzalı sürümleri kurar; imza
  uyuşmazsa Android `INSTALL_FAILED_UPDATE_INCOMPATIBLE` verir.
- Mobil kabuk için instrumented test yok; rota/geri davranışı birim testleri ve
  cihaz turuyla korunuyor.
- Film oynatıcısından dönüş kütüphaneye iner (detay ekran durumunda).
- Kayıt silme onaysızdır (TV paritesi).

## Lisans

MIT — bkz. `LICENSE`.
