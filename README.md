# App Rozcestník 1.0.11

Nativní aplikace pro Android 6.0 a novější. Otevřete tuto složku v Android Studiu s JDK 17 a Android SDK 35. Po synchronizaci Gradlu lze aplikaci spustit tlačítkem Run. Pro příkazové sestavení s nainstalovaným Gradlem 8.9 použijte `gradle :app:assembleDebug`.

Katalog je v `app/src/main/assets/catalog.json`. Každá položka obsahuje veřejný repozitář pod účtem carbik007 a poslední údaje z GitHub Releases dostupné při sestavení. Aplikace načítá nová vydání při spuštění i po klepnutí na obnovu. Při výpadku připojení použije naposledy uložené údaje. Klepnutí na ikonu spustí nainstalovanou aplikaci. Pokud aplikace není dostupná v telefonu, ikona otevře její stránku na GitHubu. Tlačítko **GitHub** otevře nejnovější vydání nebo repozitář. Tlačítko **Sdílet** použije odkaz na APK daného vydání, případně na stránku nejnovějšího vydání.

Android při aktualizaci vyžaduje stejný podpis jako u nainstalované verze. Pro sestavení aktualizace použijte původní podpisový klíč.

Další veřejný repozitář přidáte tlačítkem **+**. Pro spuštění vlastní aplikace z ikony můžete při přidání zadat její ID balíčku Android. Vlastní položky jsou uložené v telefonu. Vlastní položku odeberete dlouhým stiskem její ikony. Pro změnu pořadí podržte řádek karty a přetáhněte jej na jinou kartu. Pořadí se uloží do telefonu.

Tlačítkem **Tagy** na kartě přidáte nebo odeberete tagy oddělené čárkou. Výběrem tagu nahoře zobrazíte odpovídající karty. Při přetahování se předem ukáže místo vložení. Přesun ve filtrovaném seznamu zachová pozice skrytých karet. GNSS Monitor se spouští z instalace v telefonu. Jeho karta načítá vydání z repozitáře carbik007/GNSS-Monitor.

Rozcestník při spuštění kontroluje vlastní novou verzi v GitHub Releases. Pokud má novější vydání přiložené APK, nabídne přímé stažení. Instalaci potvrzuje uživatel v Androidu.

Aktuální verze Rozcestníku je v záhlaví. Tlačítko se sluncem nebo měsícem přepíná tmavý a světlý vzhled. Volba se ukládá do telefonu.

NDT Star Inspect odkazuje na veřejná vydání na GitHubu. Tmavý vzhled používá neonové akcenty.

Carbolova kuchařka je v katalogu s vlastní ikonou, spuštěním z telefonu a odkazy na aktuální GitHub Releases.

Známkovník je v katalogu s původní ikonou, spuštěním z telefonu a odkazy na aktuální GitHub Releases.

PrestaStock Mobile nyní načítá vydání z repozitáře carbik007/PrestaStockMobile a nabízí přímý odkaz na APK. Původní pořadí a tagy karty zůstávají zachovány.

## Automatické vydávání

Po zvýšení `versionName` a `versionCode` v `app/build.gradle` na větvi `main` sestaví GitHub Actions podepsané APK a zveřejní nové vydání. Workflow **Signed Android APK** lze spustit i ručně na `main`. Klíč a heslo jsou uloženy jako šifrované Secrets; před zveřejněním se kontroluje shoda certifikátu s vydáním 1.0.8. Existující vydání se nepřepisují.
