# Chronos Nexus

Chronos Nexus është një simulator për Design and Analysis of Algorithms. Ai ndërton një plan furnizimi dhe zhvillimi për një galaktikë me burime të kufizuara, cakton misione te flota dhe përditëson planin kur ndryshojnë kushtet. Raporti përshkruan implementimin stabil **v1.3** (`0b9e653`).

## Build, ekzekutim dhe teste

Përdor **JDK 17** dhe **Maven 3.9 ose më të ri**. `pom.xml` kompilon me `--release 17`. Nga rrënja e projektit:

~~~sh
mvn clean verify
java -cp target/classes io.chronosnexus.Main src/main/resources/demo.scenario
java -cp target/classes io.chronosnexus.Main src/main/resources/demo.scenario --full
~~~

Komanda e parë Java përdor **LOCAL**. E dyta përdor **FULL**. Për vetëm testet përdor `mvn test`. Build-i dhe të dyja demot u verifikuan në Windows 11 x64 me **Eclipse Temurin 17.0.21.1+2** dhe **Maven 3.10.2**. Si `java -version`, ashtu edhe `mvn -version` konfirmuan Java 17. `mvn clean verify` kaloi **51 nga 51 teste JUnit**, me 0 dështime, 0 gabime dhe 0 teste të anashkaluara. Matjet e performancës të raportuara më poshtë përdorën Temurin 25.0.5.1.

Inputi është skedar UTF-8 me fusha të ndara me `|`. [Skenari demo](src/main/resources/demo.scenario) dokumenton lokacionet, rrugët, depot, anijet, misionet, objektet e ndërtimit, ngjarjet dhe parametrat. Udhëtimi, afatet dhe ngjarjet shprehen në orë. Normat e stokut janë për ditë. Për misione me ngarkesë duhen regjistra stoku për resurset përkatëse në të dy skajet.

Në të dy komandat u vëzhgua kjo sjellje. Wormhole-i `AB` mbyllet në orën 1. Anija `S` niset në orën 2, kalon A → C → B dhe mbërrin në orën **6**. Dorëzon **6 njësi ushqim**, kryen **1 mision**, ka **0 dështime** dhe merr **142.5 pikë**. Ferma përfundon në orën 4.

[ScenarioReport](src/main/java/io/chronosnexus/scenario/ScenarioReport.java) jep planin, caktimet, ngarkesën e planifikuar, orarin, segmentet, ndërtimet, parashikimin fillestar të mungesave, vendimet pas ngjarjeve, pikët dhe statistikat e ekzekutimit. Sasia realisht e pranuar gjendet te `resources-delivered`. Statistikat japin gjithashtu vlerësimin e mbijetesës, mungesat dhe shpërdorimin, misionet e kryera e të dështuara, distancën, karburantin, transportin dhe rrezikun. `graph-node-expansions` numëron zgjerimet, `states-explored` nxjerrjet nga radha dhe `candidates-evaluated` kandidatët e harqeve. `search-space-reduction` është përqindja e kandidatëve të refuzuar ndaj atyre të shqyrtuar. Jepet edhe numri i ngjarjeve, koha mesatare e riplanifikimit, koha e simulimit me llogaritjen e raportit dhe shuma e kulmeve të grupeve të heap-it. Statistika `execution-ms` nuk përfshin leximin e inputit ose shtypjen e raportit.

## Formulimi, strukturat dhe kufizimet

Le të jetë $G=(V,E)$ një multigraf i drejtuar. Nyjat përfaqësojnë planetë, koloni e stacione. Harqet mund të jenë standarde ose wormholes dhe mbajnë distancë, kohë, karburant, rrezik, kapacitet, besueshmëri dhe status. Një mision ka origjinë, destinacion, ngarkesë, afat, prioritet dhe aftësi të kërkuara. Vendimet janë caktimi i anijes, koha e ngarkimit, itinerari, sasia e furnizimit dhe objektet që ndërtohen. Orari duhet t'i respektojë disponueshmërinë e anijes, afatin, aftësitë, karburantin, kapacitetet e anijes, të segmenteve e të depove dhe pragun e besueshmërisë së misionit.

[GalaxyGraph](src/main/java/io/chronosnexus/graph/GalaxyGraph.java) indekson nyjat dhe harqet sipas ID-së dhe mban listë të ID-ve të harqeve dalëse për çdo origjinë. Mbyllja e një harku prek vetëm ID-në e tij, edhe kur ka disa harqe mes të njëjtave nyja. Grafi përdor hapësirë $O(V+E)$. Kërkimi sipas ID-së dhe ndryshimi i statusit kushtojnë $O(1)$ të pritur. Leximi i $d$ harqeve dalëse ndërton një listë në $O(d)$ kohë dhe hapësirë.

Furnizimi përdor projeksion me norma konstante mes ngjarjeve. Stoku evoluon nga prodhimi minus konsumi, ngarkimet dhe ardhjet, brenda kapacitetit të depos. Mbyllja dhe rihapja e rrugëve, humbja e anijes, kërkesa urgjente dhe ndryshimi i prodhimit modelohen si ngjarje të kohëzuara. Rreziku është penalitet i mbledhshëm. Besueshmëria e anijes shumëzohet me besueshmëritë e harqeve sipas supozimit të pavarësisë. Vonesa llogaritet me marzh determinist. Koordinatat, teknologjia, mbrojtja dhe rëndësia strategjike e planetit ruhen si atribute të modelit.

## Algoritmet

### Routing me Dijkstra dhe dominancë

[RoutePlanner](src/main/java/io/chronosnexus/routing/RoutePlanner.java) përdor dy kërkime me radhë prioritare.

| Metoda | Objektivi dhe gjendja |
|---|---|
| `findRoute` | Minimizon shumën e kostove të peshuara. Për harkun me distancë $d$, kohë $t$, marzh vonese $m$, karburant $f$, rrezik $r$ dhe besueshmëri $p$, kostoja është $w_d d/s_d + w_t(t+\delta m)/s_t + w_f f/s_f + w_r r + w_p(1-p)$. Kur karburanti është i kufizuar, ruan etiketa për kosto dhe karburant. |
| `missionRoute` | Minimizon orën e mbërritjes për një anije të caktuar, duke përfshirë zhvendosjen deri te origjina dhe segmentet e ngarkuara. Gjendja mban lokacionin, fazën e ngarkimit, orën, karburantin e përdorur dhe besueshmërinë. Koha e segmentit është $(t+\delta m)/\text{shpejtësia}$, plus pritjen deri në nisje të lejuar nga kalendari. |

~~~text
hiq etiketën me çelësin më të vogël nga radha
kalo etiketat që janë hequr nga fronti i dominancës
nëse destinacioni dhe kufizimet plotësohen, rindërto segmentet
zgjero harqet e hapura dhe llogarit etiketën e re
pranoje vetëm nëse asnjë etiketë te e njëjta nyjë dhe fazë nuk e dominon
~~~

Te `findRoute`, kostot jonegative lejojnë përfundimin kur destinacioni del nga radha. Me kufi karburanti, një etiketë me kosto dhe konsum më të vogël ose të barabartë ruan çdo vazhdim të realizueshëm të etiketës së dominuar. Te `missionRoute`, krahasimi bëhet brenda së njëjtës fazë. Ora më e hershme, karburanti më i vogël dhe besueshmëria më e lartë ruajnë vazhdimet e mundshme për një kalendar fiks, ku një orë më e vonshme gatishmërie s'mund ta sjellë nisjen më herët.

Për destinacionin fillestar kërkimi mund të ndalet në $O(1)$. `findRoute` pa kufi karburanti merr deri në $O(V+E\log(E+1))$ kohë dhe $O(V+E)$ hapësirë. Me $C$ zgjerime kandidate, $K$ etiketa të shtuara në radhë dhe deri $D$ etiketa në një front, puna e kërkimit me kufizime është $O(K\log(K+1)+(C+K)D)$, plus kontrollet e kalendarit. Memoria për etiketat dhe gjurmët është deri $O(K)$, përveç grafit dhe kalendarit. $K$ mund të rritet eksponencialisht kur zgjedhjet e harqeve këmbejnë koston me karburantin. Një seri zgjedhjesh binare në graf mund të kodojë 0/1 Knapsack. [RoutePruningTest](src/test/java/io/chronosnexus/routing/RoutePruningTest.java) kontrollon një rast me 16 384 itinerare dhe 15 gjendje të nxjerra nga radha. Është shembull i dominancës së fortë.

### Greedy për furnizim dhe caktim

[StockForecast](src/main/java/io/chronosnexus/supply/StockForecast.java) rendit lëvizjet dhe projekton sasinë deri te lëvizja tjetër. Për stok $q$, rezervë $q_{min}$ dhe konsum neto (c>0), koha deri te pragu është $(q-q_{min})/c$ ditë nëse gjatë kësaj kohe s'ka lëvizje. [SupplyPlanner](src/main/java/io/chronosnexus/supply/SupplyPlanner.java) rendit kërkesat fillimisht sipas rëndësisë së resursit, pastaj sipas kohës së mungesës. Për secilin dhurues provon rrugën më të lirë dhe më të shpejtë. Oferta kufizohet nga teprica e dhuruesit, hapësira dhe nevoja e marrësit, afati dhe segmenti me kapacitetin më të vogël.

~~~text
për çdo depo me mungesë brenda horizontit
    gjej ofertën e realizueshme me koston më të ulët për njësi
    projekto daljen te dhuruesi dhe ardhjen te marrësi
    përsërit derisa të mos ketë më nevojë ose ofertë

për çdo mision të renditur sipas prioritetit, afatit, rëndësisë dhe ID-së
    për çdo anije të përshtatshme provo itinerarin dhe rezervimet
    nëse stoku mungon në nisje, provo orët kandidate të ngarkimit
    rezervo kandidatin që mbërrin më herët ose regjistro shtyrjen
~~~

[MissionScheduler](src/main/java/io/chronosnexus/scheduling/MissionScheduler.java) i zgjidh barazitë sipas kostos për orë dhe ID-së së anijes. [RouteCalendar](src/main/java/io/chronosnexus/scheduling/RouteCalendar.java) rezervon kapacitet për intervalet e segmenteve të ngarkuara. [Inventory](src/main/java/io/chronosnexus/simulation/Inventory.java) mban dy lëvizje për ID të misionit. Në ngarkim stoku debitohet deri te rezerva minimale. Në mbërritje regjistrohet sasia e pranuar brenda kapacitetit. Dërgesa e pjesshme rrit sasinë e dorëzuar. Misioni fiton statusin e përfunduar vetëm kur ngarkesa pozitive pranohet e plotë, me tolerancën numerike të implementimit. Anulimi liron rezervimet dhe regjistron ngarkesën tashmë të nisur si humbje nëse misioni ndërpritet.
Për $D$ lëvizje, projeksioni i një depoje kërkon $O(D\log(D+1))$ kohë për renditje, $O(D)$ për një lexim dhe $O(D)$ hapësirë. Me $S$ depo furnizimi kostoja përfshin renditjen $O(S\log(S+1))$ dhe, për çdo raund zgjedhjeje, deri në $S$ oferta me nga dy kërkime rruge dhe projektime stoku. Secili dhurues zgjidhet më së shumti një herë për një marrës gjatë një kalimi, prandaj deri $O(S^2)$ raunde në rastin e keq. Pa mungesa brenda horizontit, s'ka kërkime rruge. Mbajtja e projeksioneve kërkon hapësirë lineare ndaj depove dhe lëvizjeve të ruajtura, plus listën e ofertave të zgjedhura dhe hapësirën e një kërkimi rruge.

Me $M$ misione dhe $F$ anije, caktimi kushton $O(M\log(M+1)+MF)$ për renditjen dhe shqyrtimin, plus koston e tentativave. Një tentativë mund të provojë $O(D+1)$ orë ngarkimi dhe të lexojë rezervimet e depove. Për $B$ rezervime në një segment, kalendari përgjigjet në $O(1)$ kur nisja është pas rezervimit të fundit. Përndryshe një kontroll kushton deri $O(B\log(B+1))$ dhe mund të përsëritet deri $O(B+1)$ herë. Hapësira për orarin dhe kalendarin rritet me numrin e misioneve, anijeve dhe segmenteve. Zgjedhjet Greedy janë të realizueshme sipas kontrolleve të modelit. Një zgjedhje e hershme e anijes ose dhuruesit mund të pengojë një plan global me më shumë dërgesa. Mesatarja teorike varet nga shpërndarja e inputeve, e cila s'është dhënë. Matjet e mëposhtme tregojnë sjelljen në familjet e testuara.

### Dynamic Programming për 0/1 Knapsack

[ConstructionPlanner](src/main/java/io/chronosnexus/infrastructure/ConstructionPlanner.java) maksimizon $\sum_i v_i x_i$, me $x_i\in\{0,1\}$ dhe $\sum_i c_i x_i\le B$. Vlera $v_i$ është shuma e peshuar e ndikimit në resurse, popullsi, energji dhe strategji. Buxheti efektiv $B'$ është minimumi i buxhetit dhe shumës së kostove të kandidatëve të vlefshëm.

~~~text
për çdo objekt me kosto c dhe vlerë v
    për b nga buxheti efektiv deri në c
        best[b] = max(best[b], best[b-c] + v)
        shëno kur përfshirja e përmirëson rezultatin
rindërto zgjedhjet nga bitët e ruajtur
~~~

Rekurrenca provon rastet me dhe pa objektin. Iterimi zbritës siguron që një objekt të merret vetëm një herë. [ConstructionPlannerTest](src/test/java/io/chronosnexus/infrastructure/ConstructionPlannerTest.java) e krahason me enumerim në 30 raste me seed. Pa kandidatë mjafton skanimi $O(n)$. Rasti i keq kushton $O(n(B'+1))$ kohë, $O(B'+1)$ vlera dhe deri $O(n(B'+1))$ bit për rindërtim, plus listat e objekteve. Algoritmi është pseudo-polinomial. Ndërtimet modelohen si paralele dhe prodhimi ndryshon kur objekti përfundon.

### Riplanifikimi LOCAL sipas varësive

Ky është algoritmi i përshtatur për projektin. [PlanIndex](src/main/java/io/chronosnexus/simulation/PlanIndex.java) lidh planet me rrugën, anijen dhe resursin. [Simulation](src/main/java/io/chronosnexus/simulation/Simulation.java) përhap ndikimin derisa bashkësia e planeve të prekura të stabilizohet.

~~~text
përditëso flotën dhe stokun deri te ora e ngjarjes
shëno planet që preken drejtpërdrejt nga ngjarja
përsërit derisa të mos shtohet plan
    shëno planet pasuese në anijet e prekura
    shëno rezervimet që bëhen të parealizueshme pas heqjes së planeve
liro rezervimet e hequra dhe ruaj rezervimet e planeve të mbetura
riplanifiko kandidatët me flotën e projektuar dhe stokun aktual
~~~

Për shembull, nëse mbyllet rruga e misionit A, misioni B i planifikuar pas tij në të njëjtën anije mund të humbë pikën e nisjes. Një mision në anije tjetër mund të preket nëse priste që A t'ia sillte stokun. Planet e tjera dhe rezervimet e tyre ruhen. Kur mbyllet një segment i ardhshëm, segmenti në të cilin anija tashmë po udhëton mund të përfundojë. Kur rihapet një rrugë, LOCAL mund t'i rishqyrtojë të gjitha planet e panisura, sepse përfitimi mund të prekë edhe plane që s'e kanë përdorur. FULL shton në grupin fillestar të prekjes të gjitha planet e panisura dhe rishqyrton misionet e shtyra që ende janë të pranueshme. Asnjëra mënyrë nuk jep garanci për optimum global të orarit.

Për $A$ plane aktive me gjithsej $L$ segmente, indeksi zë $O(A+L)$ referenca. Ndërtimi duhet t'i lexojë këto të dhëna edhe kur preket një plan. Hashimi i `Assignment` për secilin segment mund të shtojë deri $O(\sum_i l_i^2)$ kohë për gjatësi planesh $l_i$. Në rastin e keq ka deri $A+1$ kalime të jashtme me skanim të planeve dhe kontroll të konflikteve të inventarit. Ky kontroll mund të bëjë disa kalime mbi depot dhe lëvizjet e tyre deri sa të stabilizohet lista e konflikteve. Pastaj paguhet kostoja e Greedy për kandidatët e prekur. [SimulationTest](src/test/java/io/chronosnexus/simulation/SimulationTest.java) kontrollon ruajtjen e planeve të paprekura pas një mbylljeje. [InventoryExecutionTest](src/test/java/io/chronosnexus/scenario/InventoryExecutionTest.java) kontrollon lirimin dhe ricaktimin e rezervimeve, rënien e prodhimit dhe dërgesën e pjesshme.

## Pikët e civilizimit

[ScenarioRun](src/main/java/io/chronosnexus/scenario/ScenarioRun.java) përdor këtë formulë me peshat standarde.

~~~text
score = 100 × mbijetesa + 30 × siguria e stokut + 1 × vlera e ndërtimeve
      + 10 × misionet e përfunduara − transporti − shpërdorimi
      − 10 × misionet e dështuara − 5 × rreziku − karburanti
      − 0.001 × gjendjet e routing-ut
~~~

Mbijetesa dhe siguria janë tregues në intervalin [0, 1]. Siguria merr mesataren e raporteve të stokut përballë objektivit të depos. Mbijetesa peshon mjaftueshmërinë lokale me popullsinë. Vlera 100 i jep mbijetesës ndikim më të madh se sigurisë së stokut për të njëjtën lëvizje të treguesit. Pesha 10 shpërblen misionin e përfunduar dhe penalizon dështimin në të njëjtën masë. Rreziku merr peshë 5, ndërsa penaliteti 0.001 dallon koston e kërkimit mes planeve të afërta. Karburanti përfaqëson koston energjetike. Këto janë pesha të modelit dhe mund të ndryshohen me `score-weights`. Demoja përdor peshë 0 për gjendjet. Koeficientët zyrtarë të evaluatorit mbeten të pakonfirmuar.


## Eksperimentet e integruara të v1.3

### Riprodhimi

Pas `mvn clean verify`, nga rrënja e projektit ekzekuto komandat e mëposhtme me **Python 3.11+**. Përdor emra të rinj dosjesh për çdo seri. Gjeneratori dhe skripti refuzojnë mbishkrimin e inputeve ose rezultateve.

~~~sh
python src/test/benchmark/generate.py benchmarks/datasets/seed17 original
python src/test/benchmark/generate.py benchmarks/datasets/regional-seed17 regional
python src/test/benchmark/measure.py benchmarks/datasets/seed17 benchmarks/results/repro-original-local LOCAL
python src/test/benchmark/measure.py benchmarks/datasets/seed17 benchmarks/results/repro-original-full FULL
python src/test/benchmark/measure.py benchmarks/datasets/regional-seed17 benchmarks/results/repro-regional-local LOCAL
python src/test/benchmark/measure.py benchmarks/datasets/regional-seed17 benchmarks/results/repro-regional-full FULL
~~~

[generate.py](src/test/benchmark/generate.py) përdor seed 17. Origjinali ka dy anije, ndërsa rajonali ka nga tri anije për rajon, me aftësi të lidhura me rajonin dhe rrugë konkurruese. Të dyja familjet ushtrojnë mbylljen dhe rihapjen e rrugëve dhe përdorin inventar. Madhësitë sipas rendit lokacione, rrugë dhe misione janë Small **100 / 500 / 50**, Medium **1 000 / 10 000 / 500**, Large **10 000 / 100 000 / 5 000** dhe Extreme **100 000 / 1 000 000 / 50 000**.

[measure.py](src/test/benchmark/measure.py) regjistron commit-in, SHA-256 e inputeve, versionet e mjeteve, `stdout`, `stderr`, statusin dhe kohën e procesit. Për çdo kombinim bën tri matje në JVM të veçanta, me tri ngrohje Small brenda secilës JVM. Parametrat janë `-Xms64m -Xmx2g -XX:+UseG1GC -XX:ActiveProcessorCount=4` dhe kufiri është 120 sekonda për proces. Simulimi përdor një thread aplikativ.

- **Totali** (`total_ms`) mat leximin dhe simulimin me përgatitjen e raportit pas ngrohjes. `wall_seconds` përfshin edhe nisjen e JVM-së dhe ngrohjen. Tabelat japin medianën e totalit me intervalin [min–max] dhe medianën e kohës mesatare të riplanifikimit për një ngjarje.
- **Working set** është kulmi i memories rezidente të procesit, i lexuar në Windows. Jashtë Windows-it vlera 0 e runner-it nënkupton se working set-i nuk është matur. **Heap** është shuma e kulmeve të pool-eve JVM pas reset-it në runner, që mund të kenë ndodhur në kohë të ndryshme. **Bajtet e alokuara** nga thread-i aplikativ u matën në proces të veçantë me ThreadMXBean. Ato janë punë kumulative dhe përfshijnë objekte që GC mund t'i ketë liruar.
- **Buxheti i provës** ishte 2 GiB heap dhe 120 s për proces. Kjo është një provë në madhësitë e gjeneratorit. Kontrata e evaluatorit dhe kufijtë zyrtarë të kohës e memories mbeten të pakonfirmuar.

### Seria historike e Eksperimentit 04

Matjet e ruajtura për `0b9e653` janë nga Windows, Intel Core i5-9300H me 8 GB RAM, Temurin 25.0.5.1, me parametrat e mësipërm. Numrat më poshtë janë llogaritur nga 48 rreshtat e papërpunuar të këtij commit-i. LOCAL dhe FULL marrin të njëjtin input brenda çdo familjeje dhe madhësie.

| Familja | Mënyra | Kryer | Dështuar | Njësi | Pikë | Gjendje | Totali ms | Riplan. ms | Working set MiB | Heap MiB |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Orig. Small | LOCAL | 50 | 0 | 200 | 506.403000 | 672 | 18.3 [16.6–18.6] | 2.66 | 69.9 | 3.6 |
| Orig. Small | FULL | 50 | 0 | 200 | 506.398000 | 677 | 17.7 [15.6–18.9] | 3.00 | 71.1 | 3.6 |
| Orig. Medium | LOCAL | 500 | 0 | 2000 | 3982.007676 | 6895 | 217.4 [158.2–260.8] | 40.60 | 89.0 | 33.6 |
| Orig. Medium | FULL | 500 | 0 | 2000 | 3982.001676 | 6901 | 178.1 [148.8–203.7] | 27.98 | 90.3 | 33.6 |
| Orig. Large | LOCAL | 4926 | 74 | 19704 | 37254.326138 | 70423 | 914.6 [874.9–938.8] | 130.92 | 234.4 | 133.6 |
| Orig. Large | FULL | 4926 | 74 | 19704 | 37253.702138 | 71047 | 977.5 [953.5–990.7] | 139.62 | 229.1 | 131.6 |
| Orig. Extreme | LOCAL | 49150 | 850 | 196600 | 369061.353270 | 706524 | 5254.4 [5232.4–5299.2] | 620.73 | 1338.0 | 1024.8 |
| Orig. Extreme | FULL | 49150 | 850 | 196600 | 369054.323270 | 713554 | 5910.2 [5339.9–6127.5] | 706.16 | 1346.3 | 1041.5 |
| Raj. Small | LOCAL | 50 | 0 | 200 | 471.921000 | 409 | 16.0 [14.5–19.4] | 2.90 | 69.4 | 3.6 |
| Raj. Small | FULL | 50 | 0 | 200 | 471.837000 | 493 | 24.8 [14.5–26.7] | 2.92 | 70.2 | 3.6 |
| Raj. Medium | LOCAL | 500 | 0 | 2000 | 3841.303000 | 4217 | 176.2 [132.5–220.7] | 22.78 | 89.7 | 33.6 |
| Raj. Medium | FULL | 500 | 0 | 2000 | 3839.853000 | 5667 | 136.1 [135.3–189.8] | 21.58 | 89.3 | 33.6 |
| Raj. Large | LOCAL | 5000 | 0 | 20000 | 37539.366000 | 41919 | 1183.1 [895.4–1244.9] | 143.12 | 227.9 | 134.1 |
| Raj. Large | FULL | 5000 | 0 | 20000 | 37521.992000 | 59293 | 999.8 [954.7–1336.1] | 163.70 | 236.2 | 140.6 |
| Raj. Extreme | LOCAL | 49191 | 809 | 196764 | 333382.948241 | 447569 | 5691.8 [5309.3–6053.9] | 485.10 | 1321.4 | 1026.8 |
| Raj. Extreme | FULL | 49191 | 809 | 196764 | 333184.242241 | 646275 | 5819.5 [5727.6–5977.1] | 725.32 | 1347.4 | 1033.8 |

Numri i misioneve të kryera dhe sasia e dorëzuar përputhen mes LOCAL dhe FULL në të tetë çiftet. Në Extreme rajonal, LOCAL nxori **30.7%** më pak gjendje nga radha dhe mediana e kohës mesatare të riplanifikimit ra nga **725.32** në **485.10 ms**. Rezultatet e kohës totale varen nga ngarkesa. Në Medium, për shembull, FULL pati medianë më të ulët në të dyja familjet në serinë historike.

~~~mermaid
xychart-beta
    title "Extreme LOCAL · mediana e totalit në ms"
    x-axis ["v1.0 orig.", "v1.2 orig.", "v1.3 orig.", "v1.0 raj.", "v1.2 raj.", "v1.3 raj."]
    y-axis "ms" 0 --> 9000
    bar [6665, 5436, 5254, 8077, 5449, 5692]
~~~

### Riprodhimi gjatë finalizimit

U ekzekutuan përsëri të katër komandat e matjes me Python 3.14.0 në Windows 11 dhe Temurin 25.0.5.1. Hash-et e të tetë inputeve përputhen me serinë historike. Të **48 proceset** dolën me status 0 dhe përputhën të 17 fushat deterministe të kontrolluara, përfshirë misionet, mungesat, shpërdorimin, pikët, ngjarjet dhe numëruesit e routing-ut. Maksimumi i kohës së procesit ishte **7.72 s** dhe working set-i më i lartë i regjistruar ishte **1 471.25 MiB**. Kjo tabelë jep kohën dhe memorien e serisë së re. Koha mund të ndryshojë edhe me input e rezultat operacional identik.

| Familja | Mënyra | Totali ms | Riplan. ms | Working set MiB |
|---|---|---:|---:|---:|
| Orig. Small | LOCAL | 13.6 [12.1-14.8] | 1.79 | 72.1 |
| Orig. Medium | LOCAL | 128.3 [121.2-160.7] | 24.41 | 89.8 |
| Orig. Large | LOCAL | 819.1 [797.1-847.8] | 114.31 | 220.8 |
| Orig. Extreme | LOCAL | 5811.9 [5705.0-7125.7] | 773.90 | 1417.7 |
| Orig. Small | FULL | 10.9 [10.7-16.4] | 1.91 | 71.1 |
| Orig. Medium | FULL | 149.1 [122.9-152.0] | 25.14 | 89.3 |
| Orig. Large | FULL | 887.6 [863.9-898.1] | 131.56 | 227.3 |
| Orig. Extreme | FULL | 5628.5 [5577.7-6064.0] | 714.08 | 1407.9 |
| Raj. Small | LOCAL | 12.6 [10.3-13.7] | 1.31 | 71.9 |
| Raj. Medium | LOCAL | 131.2 [127.6-132.3] | 17.23 | 89.6 |
| Raj. Large | LOCAL | 831.9 [813.5-938.1] | 109.94 | 227.3 |
| Raj. Extreme | LOCAL | 5577.7 [5427.2-5669.3] | 614.71 | 1356.6 |
| Raj. Small | FULL | 15.6 [13.5-16.0] | 1.56 | 71.4 |
| Raj. Medium | FULL | 142.5 [128.6-156.7] | 24.89 | 89.4 |
| Raj. Large | FULL | 882.4 [871.7-964.4] | 144.98 | 232.1 |
| Raj. Extreme | FULL | 6625.2 [6513.4-6772.4] | 833.67 | 1414.5 |

### Rast i pafavorshëm për routing

Te një zinxhir me $n$ nivele, rruga e shpejtë në nivelin $i$ harxhon $2^i$ karburant. Rruga e ngadaltë e kursen atë karburant, por shton po aq kohë. Para harkut të fundit, të gjitha $2^n$ kombinimet kanë kompromise të ndryshme kohë–karburant. Harku i fundit është mjaftueshëm i ngadalshëm që radha t'i nxjerrë të gjitha etiketat paraprake para mbërritjes së parë. Kjo e ushtron rritjen eksponenciale në praktikë.

| Nivele | Gjendje nga radha | Kandidatë | Refuzuar | Medianë `execution-ms` [min–max] |
|---:|---:|---:|---:|---:|
| 8 | 512 | 766 | 0% | 130.818 [128.038–147.838] |
| 10 | 2 048 | 3 070 | 0% | 171.985 [150.267–179.579] |
| 12 | 8 192 | 12 286 | 0% | 279.648 [271.134–303.678] |

Tri procese për secilin input, pa ngrohje, në të njëjtin mjedis si riprodhimi i integruar. Secili skenar dorëzoi një njësi. Për riprodhim ruaje këtë gjenerator si `generate-frontier.py` dhe ekzekutoje nga rrënja e projektit.

~~~python
from pathlib import Path

out = Path("benchmarks/datasets/routing-frontier")
out.mkdir(parents=True, exist_ok=True)
for n in (8, 10, 12):
    with (out / f"frontier-{n}.scenario").open("x", encoding="utf-8") as file:
        def row(*fields):
            print(*fields, sep="|", file=file)

        for i in range(n + 2):
            row("location", f"P{i}", "STATION", i, 0, 0)
        for i in range(n):
            step = 2**i
            row("route", f"fast{i}", f"P{i}", f"P{i+1}", "STANDARD",
                1, 1, step, 0, 10, 1, "true", 0)
            row("route", f"slow{i}", f"P{i}", f"P{i+1}", "STANDARD",
                1, 1 + step, 0, 0, 10, 1, "true", 0)
        row("route", "last", f"P{n}", f"P{n+1}", "STANDARD",
            1, 2**n + 1, 0, 0, 10, 1, "true", 0)
        row("stock", "P0", "food", 8, 0, 0, 0, 10)
        row("stock", f"P{n+1}", "food", 0, 0, 0, 0, 10)
        row("ship", "S", "P0", 10, 2**n, 2**n, 1, 0, 1, 1)
        row("mission", "M", "P0", f"P{n+1}", "food", 1, 4 * 2**n, 1, 1, 1)
~~~

~~~sh
python generate-frontier.py
java -Xms64m -Xmx2g -XX:+UseG1GC -XX:ActiveProcessorCount=4 -cp target/classes io.chronosnexus.Main benchmarks/datasets/routing-frontier/frontier-8.scenario
~~~

Përsërite komandën për `frontier-10.scenario` dhe `frontier-12.scenario`. Numëruesit tregojnë rritjen e hapësirës së kërkimit në këtë familje. Koha e CLI-së nga procese pa ngrohje ndikohet edhe nga nisja e punës së JVM-së.

### Evolucioni i implementimit

| Etapa | Ndryshimi dhe çka e kontrollon |
|---|---|
| `53e25d2` → `5cd2039` → `5c69cab` | Lista e fqinjëve dhe ndryshimi sipas ID-së, pastaj Dijkstra dhe etiketat për profile e kufi karburanti. Kontrollohen nga `GalaxyGraphTest` dhe `RoutePlannerTest`. |
| `f66c63b` → `651d938` → `9549cc0` | Parashikimi i mungesës, përzgjedhja Greedy e dhuruesit dhe caktimi i flotës me kalendar. Kontrollohen nga testet e furnizimit dhe caktimit. |
| `f2b45a4` → `435150b` | Programimi dinamik zgjedh ndërtimet nën buxhet. Indeksi i planeve i jep simulimit kandidatët për riplanifikim pas ngjarjes. |
| `4664cdd` → `36ef72b` → `b6461ac` → `8395549` | Rezervimet dhe riprova e fizibilitetit lidhin stokun me orarin. Kërkimi përfshin zhvendosjen dhe dorëzimin në një itinerar, pastaj shtohet pritja për prodhim. |
| `v1.0-baseline` · `5d5804e` | Pikë reference funksionale me 47 teste të raportuara dhe me familjen rajonale për krahasim. |
| `v1.1` · `d5b73a0` | Lexon skenarin në dy kalime dhe shton harqet pasi njihen lokacionet. `ScenarioReportTest` verifikon referencat përpara dhe rendin e harqeve. Seria historike e këtij optimizimi raportoi përmirësim të kohës dhe working set-it në 12/12 çiftet Extreme. |
| `v1.2` · `c9480c6` | Kufiri optimist kombinon disponueshmërinë e anijes dhe kohën minimale të nevojshme për segmentet. Shmang kërkimin kur kandidati s'mund ta fitojë caktimin. `MissionSchedulerTest` ushtron edhe barazitë. Extreme rajonal LOCAL shkoi nga 979 794 në 447 569 gjendje me të njëjtin rezultat operacional. |
| `v1.3` · `0b9e653` | E kontrollon dominancën para krijimit të `Label` dhe `TravelLeg`. Në 12 çiftet e izoluara Large/Extreme LOCAL, ulja mediane e alokimeve ishte 33.8–35.6% në origjinal dhe 20.6–23.0% në rajonal. Fronti, kufijtë asimptotikë dhe numëruesit kundrejt v1.2 u ruajtën. Koha totale ndryshoi sipas konfigurimit. |

Benchmark-u me **dy korridore** nga `85df70c`, i ekzekutueshëm me `java -cp target/classes io.chronosnexus.benchmark.Benchmark small local`, është provë historike e mekanizmit LOCAL/FULL. Punon pa inventar me rrugë sfondi të paarritshme për flotën. Tabelat kryesore përdorin skenarët e integruar.

## Tentativa 18 · krahasim statik i caktimit

Dega `optimization/exact-mission-scheduling`, commit `6ab185b`, përmban `ExactMissionSearch` nën `src/test/`. Kjo është një provë e veçantë e cilësisë. CLI-ja e v1.3 përdor caktimin Greedy. Eksperimenti përdor për secilin hap të kërkimit të njëjtin scheduler të itinerarit dhe rezervimit. Krahasimi është mes Greedy, enumerimit të renditjeve dhe anijeve dhe Branch and Bound (B&B), që nis me zgjidhjen Greedy dhe shkurton kur edhe kufiri optimist nuk e mund vektorin më të mirë të misioneve të përfunduara sipas prioritetit.

| Rasti | Misione të kryera Greedy / enumerim / B&B | Njësi Greedy / enumerim / B&B | Prefikse të vizituara enumerim / B&B | Prefikse të prera B&B |
|---|---:|---:|---:|---:|
| Dy misione, dy anije | 1 / 2 / 2 | 4 / 12 / 12 | 6 / 5 | 1 |
| Një mision | 1 / 1 / 1 | 4 / 4 / 4 | 3 / 1 | 1 |
| Konflikt stoku | 1 / 1 / 1 | 4 / 4 / 4 | 4 / 4 | 0 |
| Konflikt segmenti | 1 / 1 / 1 | 4 / 4 / 4 | 5 / 5 | 0 |

Te rasti i parë, Greedy kryen misionin me prioritet 2 dhe humb atë me prioritet 1. Enumerimi dhe B&B ia japin misionin e parë B-së dhe të dytin A-së, me mbërritje në orët 5 dhe 3. Pikët para penalitetit të kërkimit ishin 127 / 142 / 142. Medianat historike të solver-it ishin **0.375 / 2.274 / 1.756 ms**. Te dy konfliktet kufiri numëronte edhe misionin që mungesa e stokut ose kapaciteti i segmentit e bënte të parealizueshëm, prandaj s'kurseu prefikse. Matjet historike janë nga 72 procese në Windows me Temurin 25.0.5.1, heap deri 512 MiB, gjashtë prova dhe tri ngrohje për rast e metodë.

`proven=true` vlen për hapësirën statike të provuar. Për secilin çift mision–anije, politika e brendshme jep vetëm kandidatin që zgjedh vetë. Pritjet arbitrare, itineraret e tjera, ndarjet e ngarkesës dhe ngjarjet dinamike mbeten jashtë kësaj garancie. Kufijtë janë 6 misione, 3 anije, 12 lokacione, 36 rrugë dhe 100 000 prefikse. Me $m$ misione dhe $s$ anije, numri i prefikseve para filtrimit kufizohet nga shuma `sum(k=0..m, m!/(m-k)! × s^k)`. DFS ka thellësi deri $m$, plus kujtesën për prefikset dhe strukturat e përkohshme. Replay rindërton caktimet, krahason segmentet dhe orët dhe kontrollon sasinë e pranuar.

Nga një kopje e veçantë që e përmban referencën e eksperimentit, në Windows:

~~~sh
git switch --detach 6ab185b
mvn -B -ntp clean test
python src/test/benchmark/attempt18.py
~~~

Skripti regjistron hash-et e katër skenarëve dhe shkruan `raw.csv`, `summary.csv` dhe daljet e proceseve në një dosje të re nën `benchmarks/results/optimization-18/`. Ndërrimi LF/CRLF ndryshon SHA-256 e skedarit. Kontrolli i përmbajtjes së skenarëve mori parasysh këtë ndryshim. Riprodhimi në checkout të veçantë kaloi 55 teste dhe 72 procese, me 24 fusha deterministe që përputhen në secilin rast dhe metodë. Medianat e reja të solver-it për rastin me dy anije ishin 0.366 / 2.239 / 1.553 ms. Qasja te commit-i kërkon që dega të jetë e disponueshme në kopjen e përdorur për eksperimentin.

## Mbulimi i 18 kërkesave

| Nr. | Kërkesa | Statusi | Dëshmia ose kufizimi |
|---:|---|---|---|
| 1 | Graf i madh, dinamik, me pesha | Verifikuar | `GalaxyGraph`, `GalaxyGraphTest` dhe Extreme me një milion harqe. |
| 2 | Entitetet e galaktikës | Verifikuar | `ScenarioReader`, `Location`, `Route`, `Stock`, `Spacecraft`, `Mission` dhe `GalaxyEvent`. Disa atribute planetare shërbejnë për përfaqësim. |
| 3 | Planifikim efikas i rrugës | Verifikuar | `RoutePlannerTest`, `RoutePruningTest` dhe numëruesit e benchmark-ut. |
| 4 | Objektiva të kombinuara | Verifikuar | `CostProfile` dhe `profilesCanFavorSpeedOrFuelAndSafety`, plus kufijtë e `missionRoute`. |
| 5 | Ndarja e resurseve të kufizuara | Verifikuar | `SupplyPlannerTest` për rezervën e dhuruesit dhe përparësinë. `InventoryExecutionTest` për stokun dhe kapacitetin. |
| 6 | Caktim i flotës dhe misioneve | Verifikuar | `MissionSchedulerTest` për afatet, zhvendosjen dhe kalendarin. `InventoryExecutionTest` për aftësitë dhe pritjen. |
| 7 | Ndërtim brenda buxhetit | Verifikuar | `ConstructionPlannerTest` kundrejt enumerimit dhe `ScenarioReportTest` për efektin në përfundim. |
| 8 | Ndryshime dinamike | Verifikuar | `SimulationTest` për mbyllje e rihapje, humbje anijeje, mision urgjent dhe ndryshim prodhimi. |
| 9 | Zbulim i planeve të pavlefshme | Verifikuar | `PlanIndex`, `Inventory.conflictingPlans` dhe `productionDropInvalidatesACommitmentThatDependedOnFutureStock`. |
| 10 | Riplanifikim selektiv | Verifikuar | `changesOnlyAffectedPlansOnClosureAndMatchesTheFullBaseline` dhe provat LOCAL/FULL. |
| 11 | Parashikim dhe veprim proaktiv | Verifikuar | `StockForecastTest.forecastsTheProfessorExample` kontrollon 25 ditë. `SimulationTest` kontrollon misionin proaktiv pas rënies së prodhimit. |
| 12 | Pasiguri | Verifikuar | `accountsForDelayMarginsWhenTheProfileRequestsThem` dhe `keepsReliableAndUncongestedAlternatives`. Marzhi është determinist dhe besueshmëria përdor pavarësinë e harqeve. |
| 13 | Tri teknika algoritmike | Verifikuar | Dijkstra me etiketa, Greedy dhe Dynamic Programming, të gjitha në v1.3. |
| 14 | Algoritëm i përshtatur | Verifikuar | `Simulation.affectedPlans` propagandon invalidimin në flotë dhe inventar. Riplanifikimi lokal kontrollohet me teste dhe me matje. |
| 15 | Kompleksitet teorik | Verifikuar | Analiza më sipër jep kufijtë e kohës dhe hapësirës, rastet e favorshme e të këqija dhe supozimet. |
| 16 | Eksperimente me madhësi në rritje | Verifikuar | Dy familje, katër madhësi, dy mënyra dhe 48 procese në secilën seri të raportuar për v1.3. |
| 17 | Pruning ose heuristika | Verifikuar | Dominanca, kufiri i mbërritjes, Greedy dhe prova kundrejt enumerimit të rrugëve. |
| 18 | Buxhet i paracaktuar kohor dhe i memories | Pjesërisht | Buxheti i provës u respektua në të 48 proceset e reja. Kufijtë zyrtarë dhe inputet e evaluatorit mbeten të paverifikuara. |

Meta-optimization dhe algoritmi hibrid përshkruhen si **Advanced Challenges** në specifikim. Janë jashtë fushës së versionit të dorëzimit.

## Kufizimet dhe përfundimi

Knapsack jep zgjidhje ekzakte për objektet e ndërtimit që modeli i konsideron të pavarura. Furnizimi dhe orari janë heuristika. Rasti me dy anije tregon se një zgjedhje Greedy mund të humbë një mision, edhe kur të dy misionet janë të realizueshme bashkë. Erdhjet e stokut, pritja dhe kufizimet e flotës kontrollohen në simulim. Në skenarë të fshehtë, grumbullimi i shumë etiketave të padominuara dhe rihapja e një rruge të rëndësishme mund të rrisin ndjeshëm punën. Benchmarks të integruar ushtrojnë mbylljen dhe rihapjen. Humbja e anijes, ndryshimi i prodhimit dhe urgjencat mbulohen nga teste të fokusuara. Prova me fronte të padominuara mbulon deri në 12 nivele. Madhësitë më të mëdha të së njëjtës familje dhe ngarkesat e fshehta mbeten të paverifikuara.

Kur përfundon një ndërtim, ndikimi i tij në resurse ndahet në mënyrë të barabartë mes depove ekzistuese joenergjetike të atij lokacioni. Nëse aty ka depo energjie, ndikimi i veçantë në energji zbatohet i plotë në normën e saj të prodhimit. Ndërtimi nuk krijon depo të reja.

Pas çdo misioni, anija e bart karburantin e mbetur në caktimin pasues. Simulimi nuk modelon rimbushjen e karburantit.

Për rastet e matura, v1.3 ruajti misionet, ngarkesën dhe numëruesit e v1.2, duke ulur alokimet gjatë simulimit. Në Extreme rajonal matjet treguan më pak gjendje me LOCAL dhe më pak kohë mesatare për ngjarje. Në ngarkesat ku kufiri i Tentativës 18 s'gjeti punë për t'u prerë, enumerimi dhe B&B vizituan të njëjtin numër prefiksesh.

---

## Autor i projektit

**Ramë Hadergjonaj**<br>
Inxhinieri Kompjuterike dhe Softuerike (IKS)<br>
Projekt për lëndën *Dizajni dhe Analiza e Algoritmeve*
