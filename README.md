# Filmit

Maantieteellinen 7 sekunnin videopäiväkirja Androidille. Kun saavut tuttuun paikkaan, sovellus muistuttaa tallentamaan lyhyen hetken ja merkitsee sen henkilökohtaiselle elämän aikajanallesi — kartalla ja listana.

Mainokseton, kevyt ja täysin paikallinen. Tekijä: **Vili-Petteri** ([vili-pet](https://github.com/vili-pet)).

> Repo oli aiemmin `snappit-daily` — sovellus julkaistiin alun perin Snappit-nimisenä selain-PWA:na ja vaihtui Filmitiksi, kun se paketoitiin aidoksi Android-sovellukseksi (Capacitor).

## Asennus

Lataa uusin allekirjoitettu APK [GitHub Releases](https://github.com/vili-pet/filmit/releases)-sivulta ja avaa se puhelimessa (salli tuntemattomista lähteistä asennus).

Ensikäynnistyksessä:

1. Asetukset → **Place tracking** päälle → myönnä sijainti- ja ilmoitusluvat
2. Anna sijainnille **"Salli aina"** puhelimen asetuksista (sovelluksessa on suora painike "Open Android location settings") — muuten taustasaapumiset eivät näy
3. Säädä halutessasi tarkistusväli ja aktiiviset tunnit

## Ominaisuudet

- **7 sekunnin filmit** kamerasta (`getUserMedia` + `MediaRecorder`), esikatselu, uudelleenotto ja tallennus; tiedostotuonti varana
- **Taustaseuranta** (`@capacitor-community/background-geolocation`): pysyvä tilapalkki-ilmoitus, saapumismuistutus järjestelmäilmoituksena kun sovellus on taustalla
- **Akku mielessä**: GPS tarkistaa paikat valitulla välillä (15 / 30 / 60 / 90 min), **aktiiviset tunnit** rajataan kellonaikoina (ikkuna voi ylettää puunyli, esim. 22.00–06.00) ja ikkunan ulkopuolella paikannuspalvelu pysähtyy **kokonaan**. Lisäksi manuaalinen **Tauko**-kytkin
- **Karttanäkymä** (Leaflet + OpenStreetMap): paikat renkaina säteineen, filmit pinkeinä, popup siirtyy päivän näkymään
- **Elämän aikajana**: päivät ryhmiteltynä kuukausittain, filmit paikka- ja aikaleimoilla
- **Viikko- / kuukausi- / vuosikoosteet**: canvas + `MediaRecorder` -koodaus, peräkkäinen esikatselu varana
- **Natiivi jako/export**: yksittäinen filmi, koko päivän filmet tai valmis montaaši Androidin jakoikkunaan — videot eivät koskaan päädy galleriaan ilman erillistä jakoa
- Putki, XP ja saavutukset (mm. **1st Film**, **Streak Starter**), vaalea/tumma/järjestelmäteema, demodata-kytkin

## Privacy

- Filmit, paikat, koosteet ja pelillisyys tallennetaan **vain sovelluksen yksityiseen tallenteeseen** (IndexedDB) — **videot eivät näy puhelimen galleriassa**
- Palvelimelle ei lähetetä mediaa, koordinaatteja eikä analytiikkaa; kartta piirretään paikallisesti omasta datasta
- Tarkat koordinaatit ovat oletuksena piilossa: kartta piirtää filmit paikan keskipisteeseen, ellei "Show exact coordinates" ole päällä
- Jaetut tiedostot kirjoitetaan väliaikaisesti sovelluksen välimuistiin ja siivotaan seuraavan jaon yhteydessä
- Demodata on merkitty ja poistettavissa ilman omien filmien häviämistä

## Android-build

Vaatimukset: Node.js 22+, JDK 21, Android SDK (platform 36 + build-tools). Aseta `ANDROID_HOME` tai `android/local.properties` (`sdk.dir=...`).

```bash
npm install
npm test              # 33 yksikkötestiä
npm run android:sync  # vite build + cap sync
```

Sitten `android/`-kansiossa (JDK 21 pakollinen, esim. `JAVA_HOME`-ympäristömuuttujalla):

```bash
./gradlew assembleDebug     # debug-APK: android/app/build/outputs/apk/debug/
./gradlew assembleRelease   # allekirjoitettu APK (vaatii keystoren, alla)
```

Sovellustunnus on `pet.vili.snappit`, näkyvä nimi **Filmit**, näkymä lukittu pystyasentoon. Luvat kysytään ajonaikaisesti: kamera ja mikrofoni `getUserMedia`-kutsun yhteydessä, sijainti- ja ilmoitusluvat seurannan käynnistyessä.

### Julkaisubuild ja allekirjoitus

1. Luo keystore kerran ja säilytä se repon ulkopuolella:

   ```bash
   keytool -genkeypair -v -keystore ~/snappit-release.jks -keyalg RSA -keysize 2048 \
     -validity 10000 -alias snappit
   ```

2. Luo `android/keystore.properties` (gitignoroitu):

   ```properties
   storeFile=/absolute/path/to/snappit-release.jks
   storePassword=...
   keyAlias=snappit
   keyPassword=...
   ```

3. Aja `./gradlew assembleRelease`. Lopputulos: `android/app/build/outputs/apk/release/app-release.apk`.

**Sama avain joka buildiin** — eri avaimella signattu APK ei asennu vanhan päälle (ja poisto tyhjentää päiväkirjan). v2.0.0:n päivityksiin käytä Vili-Petterin alkuperäistä julkaisuavainta, älä luo uutta avainta.

### Android CI ja jatkuva APK-julkaisu

`.github/workflows/android.yml` ajaa lintin, testit ja Android-buildin main-pusheissa, pull requesteissa ja käsin käynnistettynä. Jokainen onnistunut build tallentaa APK:n `filmit-apk`-artefaktina.

Lisää repon **Settings → Secrets and variables → Actions → New repository secret** -sivulla neljä salaisuutta:

- `ANDROID_KEYSTORE_BASE64`: alkuperäisen julkaisu-keystoren base64-sisältö; luo Linuxissa komennolla `base64 -w0 my.jks` ja kopioi tulos salaisuuden arvoksi (älä commitoi sitä).
- `ANDROID_KEYSTORE_PASSWORD`: keystoren salasana.
- `ANDROID_KEY_ALIAS`: julkaisuavaimen alias.
- `ANDROID_KEY_PASSWORD`: julkaisuavaimen salasana.

CI purkaa keystoren väliaikaistiedostoon ja kirjoittaa gitignoroidun `android/keystore.properties`-tiedoston. `storeFile` on absoluuttinen polku, koska suhteellinen polku ratkeaa `android/app/`-hakemistosta. Tiedostot poistetaan buildin jälkeen.

Kun kaikki neljä salaisuutta ovat saatavilla, CI rakentaa allekirjoitetun release-APK:n. Main-push päivittää vain [latest-julkaisun](https://github.com/vili-pet/filmit/releases/tag/latest): nimi `2.0.<run_number>`, tiedosto `filmit.apk`; vanha `snappit-daily.apk` poistetaan. v2.0.0-julkaisu säilyy koskemattomana. VersionCode on alkuperäisen Android-workflow'n jatkuva ajonumero, versionName `2.0.<run_number>`.

Jos yksikin salaisuus puuttuu (esim. fork-PR), CI rakentaa debug-APK:n eikä julkaise sitä; main-push näyttää tästä varoituksen. Debug-avaimella allekirjoitettu vanha rolling-APK ei päivity julkaisuavaimella allekirjoitettuun versioon suoraan. Sovellus ei tarkista päivityksiä itse.

## Testit

Yksikkötestit kattavat putken ja XP:n, päiväryhmityksen, geofence-siirtymät (hysteresis), koosteen jaksonvalinnan sekä seurannan aikataulu- ja intervalliportin:

```bash
npm test
```

## Arkkitehtuuri

Pieni client-only Vite + React + TypeScript -sovellus, paketoituna Capacitor 8 -kuoreen.

- `android/app/src/main/java/pet/vili/snappit/geofence/` natiivi `FilmitGeofence`-lisäosa (`GeofencingClient`, dwell, aktiivi-ikkuna, cooldown, boot-rekisteröinti)
- `android/app/src/main/java/pet/vili/snappit/montage/` natiivi `FilmitMontage`-lisäosa (`Media3 Transformer` 720×1280 H.264 + AAC MP4)
- `src/lib/` puhdas domain: päivämäärät, streak, geofence, montage
- `src/lib/schedule.ts` aktiivituntien, cooldownin ja geofence-säteen apufunktiot (puhtaat funktiot, testattu)
- `src/lib/geofence-native.ts` & `src/lib/tracking.ts` natiivi geofence-synkka, kertaluonteinen sijaintifixi kuvatessa ja web-fallback
- `src/lib/montage-native.ts` natiivi MP4-koodaussilta, välimuistin staging/siivous, peruutus ja poisto
- `src/lib/share.ts` suora tiedostojako (`shareVideoFile`) ja peräkkäinen jako-export
- `src/lib/db.ts` IndexedDB
- `src/state/AppState.tsx` paikallinen tila, saapumisilmoituksen reititys ja seurannan kytkentä
- `src/views/` kuvaus, kartta, muistot, koosteet, asetukset

## Rajoitukset

- **Android vain (Google Play Services)** — taustaseuranta ja rautakiihdytetty MP4-koodaus nojaavat Androidin natiiveihin API:eihin (`GeofencingClient` ja `Media3 Transformer`)
- Web-fallback käyttää canvas + `MediaRecorder` -koodausta tai peräkkäistä esikatselua
- Android 10+ vaatii "Salli aina" -sijaintiluvan käsin järjestelmäasetuksista — sovellus ei voi pyytää sitä dialogilla
