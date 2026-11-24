# Chronos Nexus

Projekt universitar për dizajnin dhe analizën e algoritmeve. Simulatori i planifikuar mbulon planifikimin e rrugëve, furnizimin, caktimin e anijeve, ndërtimin e infrastrukturës dhe reagimin ndaj ngjarjeve në galaktikë.

## Build, ekzekutim dhe teste

Kërkesat e build-it janë JDK 17 ose më i ri dhe Maven 3.9. Nga rrënja e projektit ekzekuto:

```sh
mvn clean verify
java -cp target/classes io.chronosnexus.Main
```

CLI-ja shtyp `Chronos Nexus`. Smoke test-i i JUnit verifikon daljen e CLI-së.

Për të ekzekutuar vetëm testet, përdor `mvn test`.

## Grafi i galaktikës

`GalaxyGraph` e modelon galaktikën si multigraf të drejtuar me pesha. Nyjat përfaqësojnë planetë, koloni dhe stacione. Çdo rrugë ka ID unike, origjinë, destinacion, lloj (standard ose wormhole), distancë, kohë, kosto karburanti, rrezik, kapacitet, besueshmëri dhe status. Peshat janë jonegative. Rreziku dhe besueshmëria marrin vlera në [0, 1].

Grafi indekson lokacionet dhe rrugët sipas ID-së. Për secilin lokacion mban listën e ID-ve të rrugëve dalëse. Kur shtohet një rrugë, grafi kontrollon që të dy skajet ekzistojnë dhe që ID-ja është e lirë, pastaj e shton ID-në në listën e origjinës. Për të ndryshuar disponueshmërinë, grafi zëvendëson vetëm vlerën e rrugës në indeks. Kështu, mbyllja e një wormhole-i A → B nuk prek një rrugë tjetër A → B. Lista dalëse i përfshin edhe rrugët e mbyllura. Përdor `Route::available` për t'i filtruar.

Për graf me V lokacione dhe E rrugë, struktura zë O(V + E) hapësirë, plus atributet e lokacioneve. Kërkimi sipas ID-së dhe përditësimi i statusit marrin kohë O(1) të pritur. Shtimi është O(1) i amortizuar në kushte të zakonshme të hashimit. Leximi i listës dalëse merr O(d) kohë dhe hapësirë shtesë për d rrugë dalëse.
