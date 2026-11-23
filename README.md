# Chronos Nexus

Projekt universitar për dizajnin dhe analizën e algoritmeve. Simulatori i planifikuar mbulon planifikimin e rrugëve, furnizimin, caktimin e anijeve, ndërtimin e infrastrukturës dhe reagimin ndaj ngjarjeve në galaktikë.

## Faza 0

Kërkesat e build-it janë JDK 17 ose më i ri dhe Maven 3.9. Nga rrënja e projektit ekzekuto:

```sh
mvn clean verify
java -cp target/classes io.chronosnexus.Main
```

CLI-ja shtyp `Chronos Nexus`. Smoke test-i i JUnit verifikon daljen e CLI-së.

