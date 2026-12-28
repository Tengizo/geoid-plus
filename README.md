# GeoID Plus

**ქართული ID ბარათის აპი Mac-ისთვის, ისეთი, როგორიც უნდა ყოფილიყო.**
PDF-ის ხელმოწერა, my.gov.ge-ზე შესვლა და ბარათის მონაცემები ერთ გასაგებ ფანჯარაში.

*An unofficial, friendlier macOS front end for the Georgian ID card. English summary below.*

> **არაოფიციალური პროექტია.** არ არის დაკავშირებული სახელმწიფო სერვისების განვითარების სააგენტოსთან (PSDA) ან my.gov.ge-სთან.

| ბარათის დეტალები | PDF-ის ხელმოწერა | my.gov.ge |
|---|---|---|
| ![](docs/details.png) | ![](docs/pdf.png) | ![](docs/mygov.png) |

<sub>სქრინებზე სატესტო ბარათია, ამიტომ წერია „გამცემი არ არის Geo Root CA“.</sub>

## რა სჯობს

- **მეორედ გახსნა ერორს არ აგდებს.** ღია ფანჯარა უბრალოდ წინ ამოდის.
- **my.gov.ge ღია აპზეც მუშაობს.** საიტის მოთხოვნა ცალკე ფანჯარაში იხსნება.
- **PIN-ის დარჩენილი ცდები ჩანს შეყვანამდე**, ბოლო ცდაზე კი გაფრთხილებს.
- **PDF ჩააგდე და მოაწერე ხელი.** ორიგინალს არასოდეს გადააწერს.
- **ბარათის დეტალები ფოტოთი**, PIN1-ის შეყვანის შემდეგ.
- შეტყობინებები ამბობს, რა მოხდა და რა უნდა ქნა.

## დაყენება

გახსენი **Terminal** (⌘ + Space, აკრიფე `Terminal`, Enter), ჩასვი ეს ხაზი და დააჭირე Enter:

```bash
curl -fsSL https://raw.githubusercontent.com/Tengizo/geoid-plus/main/install.sh | bash
```

სულ ეს არის. აპი თვითონ გაიხსნება და my.gov.ge-ს ბმულებიც მასზე იქნება მიბმული. **ოფიციალური აპის დაყენება არ გჭირდება:** თუ ის Mac-ზე
არ არის, ინსტალატორი საჭირო ფაილებს (დაახლოებით 230 MB) პირდაპირ id.ge-დან წერს და PSDA-ს ხელმოწერას ამოწმებს. სანამ გაუშვებ,
შეგიძლია [install.sh](install.sh) წაიკითხო.

- **განახლება:** დახურე აპი და იგივე ხაზი თავიდან გაუშვი.
- **წაშლა:** `GeoID Plus` Applications-იდან ნაგავში გადაიტანე. თუ ოფიციალური აპიც გიყენია, my.gov.ge ისევ მას გახსნის.
- **რატომ Terminal?** ორჯერ დაკლიკებით დასაყენებელ აპს Apple-ის ფასიანი სერტიფიკატი სჭირდება, რომელიც პროექტს ჯერ არ აქვს.

## რომელი PIN სად

| კოდი | რისთვის |
|---|---|
| PIN1 | შესვლა და ბარათის დეტალები |
| PIN2 | სატრანსპორტო, მხოლოდ ხელმოწერის გასააქტიურებლად |
| PIN3 | დოკუმენტის ხელმოწერა |

რამდენიმე არასწორი ცდის შემდეგ PIN იბლოკება. თუ კოდი არ გახსოვს, ნუ გამოიცნობ.

## უსაფრთხოება

- ბარათს, PIN-სა და ხელმოწერას PSDA-ს **უცვლელი** მოდულები ამუშავებს. GeoID Plus ცვლის გამშვებსა და ფანჯრებს.
- PIN-ს აპი არ ინახავს და არსად აგზავნის. ბარათის მონაცემები მხოლოდ მეხსიერებაშია და ბარათის ამოღებისას ქრება.
- my.gov.ge-ს ფანჯარაში ყოველთვის წერია, რომელი საიტი ითხოვს. სხვა მისამართი თუ დაინახე, გააუქმე.
- ამ რეპოზიტორიაში PSDA-ს ფაილები **არ არის**: ინსტალატორი მათ შენს Mac-ზე დაყენებული ოფიციალური აპიდან ან პირდაპირ id.ge-დან იღებს.

## რა არის შემოწმებული

ადრეული ვერსიაა. სატესტო ბარათით და ადგილობრივი სერვერით შემოწმებულია PDF-ის ხელმოწერა, საიტიდან შესვლა და ხელმოწერა, არასწორი
PIN და გაუქმება. ნამდვილ ბარათზე შემოწმებულია წაკითხვა PIN-ის გარეშე; **ნამდვილი PIN-ით ხელმოწერა და შესვლა ჯერ დადასტურებული არ
არის.** თუ სცადე, დაწერე [Issues](https://github.com/Tengizo/geoid-plus/issues)-ში. PIN, პირადი ნომერი და ფოტო იქ არ გამოაქვეყნო.

- macOS 12 ან უფრო ახალი. Apple Silicon-ზე საჭიროა Rosetta, როგორც ოფიციალურ აპს.
- **Windows:** ჯერ არ არის.

## დეველოპერებისთვის

`./build.sh` (JDK 17–21, Xcode Command Line Tools და ოფიციალური აპი) აწყობს `build/GeoID Plus.app`-ს.

| | |
|---|---|
| `src/host` | macOS გამშვები (Objective-C): ბმულებისა და ფაილების გადაცემა |
| `src/container` | PSDA-ს OSGi მოდულების ჩამტვირთავი |
| `src/ui` | ფანჯრები (JavaFX) |
| `tests` | პროგრამული ბარათი და my.gov.ge-ს შემცვლელი სერვერი. ნამდვილი ბარათი და PIN არ სჭირდება |

ტესტის გაშვება: `T=$(tests/newdir.sh /tmp) && tests/run.sh "$T" sign "$T/ხელშეკრულება 2026.pdf"`

## English

GeoID Plus replaces the launcher and the windows of Georgia's official ID card app on macOS. It fixes the "can't run two
copies" error that breaks my.gov.ge sign-in while the app is open, shows remaining PIN tries before you type, and makes
PDF signing drag and drop. Card access, PIN handling and signatures still go through the official, unmodified modules,
which are **not** included here: the installer takes them from the official app on your Mac or, if there is none, downloads it
from id.ge and checks PSDA's code signature. Run the command above; it also makes GeoID Plus the handler for my.gov.ge links. Early version: signing and
sign-in with a real PIN are not confirmed yet. Not affiliated with PSDA. MIT licensed (our code only).
