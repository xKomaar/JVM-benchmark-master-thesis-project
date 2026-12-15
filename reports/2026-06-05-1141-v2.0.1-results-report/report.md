# Benchmark report: `2026-06-05-1141-v2.0.1-results`

Generated at: `2026-06-07T22:59:49`

## Overview

- Runs: `486`
- Measured runs: `426`
- Campaigns: `29`
- Quality findings: `19`
- Image tags: `v2.0.1`
- Commits: `0ac056d33bba, 1f3dfafd2feb`

## Thesis Summary

| thesis | canonical_source | result | assessment | notes |
| --- | --- | --- | --- | --- |
| Native Image znacząco poprawia cold start | baseline / scenario-01-startup | median JVM/native ready ratio: platform 15.77x, virtual 14.93x, reactive 16.20x | potwierdzona | Niższy czas ready dla native jest głównym wynikiem startup. |
| Native Image istotnie zmniejsza początkowy RSS | baseline / scenario-01-startup | median JVM/native RSS ratio: platform 3.770x, virtual 3.658x, reactive 4.293x | potwierdzona | RSS startup jest lepszym głównym dowodem footprintu niż mixed workload. |
| Virtual threads pomagają przy blokującym DB I/O, gdy limitem są platform threads | db-thread-scarcity / scenario-02-db-io | virtual/platform throughput: JVM 1.894x, native 1.930x | potwierdzona | Ten test celowo izoluje ograniczoną pulę workerów platformowych. |
| Model reaktywny może pomagać w scenariuszach zdominowanych oczekiwaniem, ale jego wynik względem virtual zależy od scenariusza | db-thread-scarcity / scenario-02-db-io oraz stress / scenario-03-http-fanout | reactive/platform throughput: DB JVM 1.679x, HTTP JVM 4.984x | potwierdzona częściowo | Wniosek dotyczy konkretnej nieblokującej implementacji; bezpośrednie porównanie z virtual zależy od scenariusza i bibliotek. |
| Virtual threads nie przyspieszają samej pracy CPU | cpu-control / scenario-04-cpu-bound | virtual/platform JVM throughput: 1.003x, reactive/platform JVM throughput: 1.000x | potwierdzona | Wartości blisko 1.0 oznaczają brak magicznego przyspieszenia CPU przez model wątków. |
| Native Image nie gwarantuje wyższego throughputu długotrwałej usługi | baseline / scenario-05-memory-bound | native/JVM memory-bound throughput: platform 0.306x, virtual 0.382x, reactive 0.360x | potwierdzona | Wartości poniżej 1.0 pokazują przewagę JVM/JIT w workloadzie alokacyjnym. |


## Scenario Interpretation Matrix

| scenario | source_tables | observed_result | alignment | interpretation | writing_use | caveat |
| --- | --- | --- | --- | --- | --- | --- |
| Zimny start | startup-summary, startup-control | Native/JVM ready: platform 15.77x, virtual 14.93x, reactive 16.20x; Native/JVM RSS: platform 3.770x, virtual 3.658x, reactive 4.293x; lowest ready servlet-platform-native 929.0 ms | zgodny z oczekiwaniami | Kompilacja AOT eliminuje koszt startu JVM, ładowania klas i dojrzewania kodu JIT w fazie gotowości aplikacji. | Rozdz. 7.2 oraz 8.1-8.2 jako główny dowód przewagi Native Image w krótkotrwałym uruchomieniu. | Ze względu na ostrzeżenia zmienności startup należy preferować mediany i osobno wspomnieć różnicę pierwszego powtórzenia. |
| DB I/O - baseline | db-baseline | VT/platform JVM=1.237x, reactive/platform JVM=0.533x, VT/platform native=0.988x, reactive/platform native=0.607x | częściowo zgodny | Przy umiarkowanym obciążeniu sama obecność operacji DB nie wystarczyła, aby platformowa pula workerów była zawsze dominującym ograniczeniem. | Rozdz. 7.3 jako wynik bazowy; w dyskusji zestawić z kontrolami scarcity i pool-scaling. | Słabszy wynik reactive w baseline dotyczy konkretnego stosu WebFlux/R2DBC i nie powinien być uogólniany na każdy system reaktywny. |
| DB I/O - thread scarcity | db-thread-scarcity | VT/platform JVM=1.894x, reactive/platform JVM=1.679x, VT/platform native=1.930x, reactive/platform native=1.667x | wyraźnie zgodny z oczekiwaniami | Kontrolowane ograniczenie platformowych workerów ujawniło mechanizm, w którym VT i reactive obsługują więcej operacji oczekujących bez zajmowania tej samej liczby wątków platformowych. | Rozdz. 7.5 i 8.4 jako główny eksperyment potwierdzający hipotezę dla blokującego I/O. | Wniosek jest warunkowy: dotyczy konfiguracji, w której limitem jest pula workerów, a nie pula połączeń DB. |
| DB I/O - skalowanie workerów | db-thread-scaling | VT/platform JVM throughput przy Tomcat workers: 5=3.663x, 10=1.843x, 20=0.949x, 40=0.938x | wyjaśnia mechanizm | Przewaga VT maleje wraz ze zwiększaniem liczby workerów platformowych, co wskazuje, że wcześniejszy efekt wynikał z ograniczenia zasobu, a nie z uniwersalnej przewagi modelu. | Rozdz. 8.4 jako argument, że hipotezę należy formułować warunkowo. | Przy większej liczbie workerów throughput platform może być porównywalny lub wyższy, więc nie należy pisać, że VT zawsze wygrywają w DB I/O. |
| DB I/O - skalowanie puli DB | db-pool-scaling | VT/platform JVM throughput przy DB pool: 5=0.988x, 10=0.981x, 20=0.935x | kontrpróba wobec prostego oczekiwania | Gdy wspólnym ograniczeniem staje się pula połączeń lub przepustowość bazy, dodatkowa współbieżność po stronie aplikacji nie zwiększa trwałej przepustowości. | Rozdz. 8.4 i 8.10 jako ograniczenie uogólnienia wyników DB. | Nie należy dostrajać DB stress tylko po to, aby VT wygrywały; ten wynik jest istotnym ograniczeniem mechanizmu. |
| DB I/O - stress | baseline-vs-stress | servlet-platform-jvm stress/baseline req/s=0.649x, p95=2.811x; servlet-virtual-jvm stress/baseline req/s=0.506x, p95=6.652x; reactive-jvm stress/baseline req/s=1.050x, p95=2.022x; servlet-platform-native stress/baseline req/s=0.540x, p95=3.152x; servlet-virtual-native stress/baseline req/s=0.532x, p95=7.471x; reactive-native stress/baseline req/s=0.733x, p95=3.151x | częściowo odwrotny od prostego oczekiwania | Pod większym obciążeniem przepustowość DB spadała u wariantów blokujących, a opóźnienia rosły, co pokazuje nasycenie zasobów współdzielonych. | Rozdz. 7.4 i 8.4 jako uzupełnienie, że DB stress nie jest czystym testem liczby wątków. | Interpretacja wymaga zestawienia z db-pool-scaling, ponieważ ograniczeniem może być DB pool lub sama baza. |
| HTTP fan-out - baseline | http-fanout-baseline | VT/platform JVM=1.226x, reactive/platform JVM=1.100x, VT/platform native=1.200x, reactive/platform native=0.978x | w większości zgodny | Oczekiwanie na odpowiedzi upstream sprzyja modelom współbieżności niewiążącym jednego platformowego workera z całym czasem oczekiwania. | Rozdz. 7.3 jako łagodniejsza wersja efektu widocznego w stress i steady-state. | W baseline Native Image ma wysoki throughput także dla platform, dlatego przewaga modelu współbieżności jest mniej jednoznaczna niż w stress. |
| HTTP fan-out - stress | http-fanout-stress | VT/platform JVM=7.271x, reactive/platform JVM=4.984x, VT/platform native=9.944x, reactive/platform native=7.040x | wyraźnie zgodny z oczekiwaniami | Jest to najczytelniejszy scenariusz network-bound: platformowy wariant nasyca workery blokującym oczekiwaniem, a VT/reactive utrzymują znacznie większą przepustowość. | Rozdz. 7.4, 8.4 i 8.5 jako główny dowód przewagi modeli obsługujących dużą liczbę operacji oczekujących. | W native reaktywny wariant jest efektywny pamięciowo, ale throughput i p95 zależą od konkretnego przebiegu. |
| HTTP fan-out - skalowanie VUS | http-scaling | VT/platform JVM: 10=2.988x, 25=4.582x, 50=5.122x; reactive/platform JVM: 10=3.267x, 25=4.807x, 50=5.011x | wyjaśnia punkt nasycenia | Platformowy wariant utrzymuje prawie stałą przepustowość przy rosnącym VUS, natomiast VT i reactive skalują się do wyższej liczby równoległych oczekiwań. | Rozdz. 8.4-8.5 jako mechaniczne wyjaśnienie wyniku HTTP stress. | Skalowanie dotyczy kontrolowanego opóźnienia upstream, a nie pełnego spektrum opóźnień sieciowych. |
| CPU-bound | cpu-control, steady-state | VT/platform JVM=1.003x, reactive/platform JVM=1.000x, native/JVM platform=0.859x, native/JVM virtual=0.870x | zgodny z oczekiwaniami | Modele współbieżności pozostają blisko 1.0x, ponieważ test ogranicza dostępna moc CPU, a nie liczba operacji oczekujących. | Rozdz. 7.6 i 8.6 jako kontrola negatywna dla VT/reactive oraz argument o przewadze JIT w części obliczeniowej. | Wniosek dotyczy aplikacyjnego endpointu CPU-bound i powinien być zestawiony z JMH jako referencją mikrobenchmarkową. |
| Memory-bound | memory-bound, memory-control, steady-state | VT/platform JVM=1.555x, reactive/platform JVM=0.914x, native/JVM platform=0.306x, native/JVM virtual=0.382x | częściowo zgodny, częściowo nieoczekiwany | JVM/JIT uzyskuje wyraźnie wyższy throughput niż Native Image, natomiast przewaga VT pojawia się dopiero przy współbieżności i wymaga ostrożnej interpretacji. | Rozdz. 7.9, 8.7 i 8.10 jako przykład, że wynik zależy od dominującego zasobu i metryk. | Przewaga VT w memory-bound nie dowodzi, że VT przyspieszają pamięć; możliwe są efekty kolejkowania, planowania i GC. |
| Memory-bound - kontrola VUS | memory-control | VT/platform JVM throughput przy VUS: 1=1.001x, 2=1.356x, 5=1.243x, 10=1.410x | wyjaśnia wynik nieoczekiwany | Przy VUS=1 warianty platform i VT są praktycznie równe, a różnica pojawia się pod współbieżnością, co przesuwa interpretację z samego kosztu alokacji na zachowanie kolejek i runtime. | Rozdz. 8.7 jako ograniczenie mocnej interpretacji memory-bound. | Do jednoznacznego wyjaśnienia przydałyby się dodatkowe metryki GC, alokacji i czasu CPU. |
| Mixed workload - baseline | mixed-baseline | VT/platform JVM=1.158x, reactive/platform JVM=1.062x, native/JVM platform=3.059x, native/JVM virtual=2.738x, native/JVM reactive=2.835x | częściowo zgodny | Scenariusz mieszany łączy DB, HTTP i logikę domenową, więc wynik nie izoluje jednego mechanizmu; wyraźna przewaga Native Image w baseline może być związana z krótkim pomiarem i profilem pracy. | Rozdz. 7.3 i 8.8 jako realistyczne, ale mniej diagnostyczne podsumowanie. | Nie używać mixed baseline jako samodzielnego dowodu ogólnej przewagi Native Image w usługach długotrwałych. |
| Mixed workload - stress | mixed-stress | VT/platform JVM=1.162x, reactive/platform JVM=1.074x, VT/platform native=1.349x, reactive/platform native=1.148x, native/JVM virtual=2.101x | zgodny, ale zależny od metryki | Pod większym obciążeniem VT zwiększa throughput, a reactive-native zachowuje niski RSS, więc wniosek zależy od tego, czy priorytetem jest przepustowość, opóźnienie czy pamięć. | Rozdz. 8.8-8.9 jako tabela kompromisów technologicznych. | W scenariuszu mixed raport wskazuje ostrzeżenia dla próbek RSS wariantów native, dlatego RSS należy traktować pomocniczo. |
| Steady-state HTTP/CPU/memory | steady-state, long-run-comparison | HTTP VT/platform JVM=7.637x, HTTP reactive/platform JVM=8.975x, CPU VT/platform JVM=1.001x, memory native/JVM platform=0.263x, memory VT/platform JVM=1.369x | potwierdza główne zależności po dłuższej rozgrzewce | Dłuższy pomiar wzmacnia wnioski o HTTP fan-out, neutralności CPU-bound i słabszym throughput Native Image w memory-bound. | Rozdz. 8.3 i 8.10 jako odpowiedź na pytanie o usługi długotrwałe. | Reactive-native w HTTP steady-state ma wysoką zmienność throughput, więc nie należy nadmiernie interpretować dokładnej wartości tej relacji. |

## Hypothesis Verification

| hypothesis | verdict | evidence | scope | recommended_text |
| --- | --- | --- | --- | --- |
| H1: GraalVM Native Image skraca czas zimnego startu względem JVM/JIT. | potwierdzona | Ready JVM/native: platform 15.77x, virtual 14.93x, reactive 16.20x. | Dotyczy konfiguracji minimalnego startu i pomiaru gotowości aplikacji. | W badanym środowisku obrazy natywne osiągały gotowość wielokrotnie szybciej niż warianty JVM. |
| H2: GraalVM Native Image zmniejsza początkowe zużycie pamięci RSS. | potwierdzona | RSS JVM/native: platform 3.770x, virtual 3.658x, reactive 4.293x. | Najsilniejszy dowód dotyczy RSS po starcie i pierwszym żądaniu, a nie każdej fazy pracy długotrwałej. | Początkowy footprint RSS był wyraźnie niższy w wariantach Native Image. |
| H3: Wątki wirtualne zwiększają skalowalność blokującego I/O przy ograniczonej puli workerów. | potwierdzona warunkowo | DB thread-scarcity VT/platform: JVM 1.894x, native 1.930x; thread-scaling pokazuje zanikanie przewagi po zwiększeniu liczby workerów. | Hipoteza jest potwierdzona dla konfiguracji z ograniczoną liczbą platformowych workerów. | Wątki wirtualne poprawiały wynik wtedy, gdy ograniczeniem była liczba workerów zajętych oczekiwaniem. |
| H4: Model reaktywny jest konkurencyjny w obciążeniach zdominowanych oczekiwaniem. | potwierdzona częściowo | Reactive/platform JVM: DB scarcity 1.679x, HTTP stress 4.984x. | Wynik jest silniejszy dla HTTP fan-out niż dla DB baseline; zależy od kosztu WebFlux/R2DBC i ścieżki nieblokującej. | Model reaktywny był korzystny głównie w scenariuszach, w których narzut potoku był mniejszy niż koszt blokującego oczekiwania. |
| H5: Modele współbieżności nie przyspieszają pracy CPU-bound. | potwierdzona | CPU-control VT/platform JVM 1.003x, reactive/platform JVM 1.000x; steady-state CPU VT/platform JVM 1.001x. | Dotyczy przyjętego endpointu CPU-bound oraz limitu CPU środowiska. | Wyniki CPU-bound pozostawały blisko 1.0x, co potwierdza, że VT/reactive nie zwiększają dostępnej mocy obliczeniowej. |
| H6: Native Image nie gwarantuje wyższego throughputu w usługach długotrwałych. | potwierdzona | Memory-bound native/JVM throughput: platform 0.306x, virtual 0.382x; steady-state memory native/JVM platform 0.263x. | Najmocniej widoczne w workloadzie pamięciowym i CPU-bound; w mixed/native wyniki są bardziej zależne od metryki. | Kompilacja AOT poprawiała start i początkowy RSS, lecz nie dawała jednolitej przewagi throughputu w pracy ustalonej. |
| H7: Skuteczność VT/reactive zależy od dominującego zasobu. | potwierdzona | HTTP stress i DB scarcity pokazują przewagi VT/reactive, CPU-control pozostaje blisko 1.0x, a db-pool-scaling pokazuje zanik przewagi po zmianie wąskiego gardła. | Dotyczy porównywanych klas obciążeń: I/O-bound, network-bound, CPU-bound, memory-bound i mixed. | Wyniki należy interpretować przez pryzmat dominującego zasobu, a nie samej technologii. |

## Thesis Chapter Map

| chapter_section | use | primary_tables | primary_figures | writing_note |
| --- | --- | --- | --- | --- |
| 7.1 Charakterystyka finalnego zestawu pomiarów | Opisać liczbę przebiegów, warianty, kampanie kontrolne, steady-state i ostrzeżenia jakościowe. | runs.csv, campaign-config.csv, quality-notes.csv | brak obowiązkowego wykresu | Zaznaczyć, że raport łączy kampanie bazowe, kontrolne i dłuższe steady-state. |
| 7.2 Zimny start i początkowy narzut pamięciowy | Przedstawić ready time, first request oraz RSS po starcie. | startup-summary.csv, startup-control.csv, ratios.csv | startup-ready.svg, startup-rss.svg | Użyć median; ostrzeżenia CV przenieść do 7.10 lub 8.10. |
| 7.3 Seria bazowa | Pokazać DB, HTTP, CPU, memory i mixed przy umiarkowanym obciążeniu. | db-baseline.csv, http-fanout-baseline.csv, cpu-baseline.csv, memory-bound.csv, mixed-baseline.csv | wybrane wykresy throughput/p95, nie wszystkie naraz | Nie wyciągać jeszcze ostatecznych wniosków; baseline jest punktem odniesienia. |
| 7.4 Seria wysokiego obciążenia | Pokazać HTTP stress i mixed stress oraz zmianę baseline vs stress. | http-fanout-stress.csv, mixed-stress.csv, baseline-vs-stress.csv | http-fanout-stress-throughput.svg, http-fanout-stress-p95.svg | HTTP stress jest jednym z najmocniejszych wyników dla VT/reactive. |
| 7.5 Kontrola ograniczonej współbieżności DB | Przedstawić scarcity, thread-scaling i pool-scaling jako zestaw wyjaśniający mechanizm. | db-thread-scarcity.csv, db-thread-scaling.csv, db-pool-scaling.csv, mechanism-notes.csv | db-thread-scarcity-throughput.svg, db-thread-scarcity-p95.svg | To najważniejsze miejsce do warunkowej interpretacji zalet VT w DB I/O. |
| 7.6 Kontrola CPU | Pokazać neutralność modeli współbieżności i niższy throughput Native Image. | cpu-control.csv, jmh-summary.csv, steady-state.csv | cpu-control-throughput.svg, steady-state-cpu-throughput.svg | CPU-bound pełni rolę kontroli negatywnej dla VT/reactive. |
| 7.7 JVM/JIT vs GraalVM Native Image | Zestawić startup, RSS oraz throughput w CPU/memory/mixed. | thesis-summary.csv, scenario-interpretation.csv, steady-state-ratios.csv | ratio-native-startup-i-rss.svg, memory-bound-throughput.svg | Oddzielić start od pracy ustalonej; to najważniejsze rozróżnienie dla Native Image. |
| 7.8 Platform threads, virtual threads i reactive | Porównać modele współbieżności w DB, HTTP, CPU, memory i mixed. | tradeoff-summary.csv, long-run-comparison.csv, safe-claims.csv | ratio-virtual-reactive-vs-platform-dla-i-o.svg | Nie pisać o uniwersalnej przewadze VT/reactive; opisać warunki, w których przewaga się ujawnia. |
| 7.9 Przepustowość, opóźnienia i RSS | Omówić przypadki, w których najlepszy throughput, p95 i RSS wskazują różne warianty. | tradeoff-summary.csv, recommended-figures.csv | scatter-*.svg, steady-state-memory-rss.svg | To miejsce na pojęcie efektywności, a nie tylko wydajności. |
| 7.10 Stabilność wyników | Zebrać CV, warningi, brak błędów krytycznych i ograniczenia RSS/pinning. | quality-checks.csv, quality-notes.csv, limitations.csv | *-repeats.svg | Ostrzeżenia nie przekreślają runa, ale zawężają siłę niektórych wniosków. |
| 8 Dyskusja i 9 Podsumowanie | Odpowiedzieć na hipotezy i pytania badawcze. | hypothesis-verification.csv, draft-paragraphs.csv, safe-claims.csv | wybrane wykresy ratio | Dyskusja powinna mówić o mechanizmach, ograniczeniach i kompromisach, a nie powtarzać tabel. |

## Throughput Latency RSS Trade-Offs

| source_table | scenario | best_throughput_or_ready | best_p95 | lowest_rss | metric_alignment | interpretation |
| --- | --- | --- | --- | --- | --- | --- |
| startup-summary | scenario-01-startup | servlet-platform-native 929.0 ms | n/a | reactive-native 37.55 MB | spójny kierunek Native Image | W startup kluczowe metryki faworyzują obrazy natywne, choć należy uwzględnić zmienność pierwszych powtórzeń. |
| db-baseline | scenario-02-db-io | servlet-virtual-jvm 722.7 req/s | servlet-virtual-native 68.16 ms | servlet-virtual-native 50.73 MB | kompromis metryk | Najlepszy wariant zależy od metryki, co wymaga osobnego omówienia wydajności i efektywności. |
| db-thread-scarcity | scenario-02-db-io | servlet-virtual-native 369.1 req/s | reactive-native 191.4 ms | servlet-virtual-native 54.53 MB | kompromis metryk | Najlepszy wariant zależy od metryki, co wymaga osobnego omówienia wydajności i efektywności. |
| http-fanout-baseline | scenario-03-http-fanout | servlet-virtual-native 314.1 req/s | servlet-virtual-native 234.4 ms | servlet-platform-native 77.64 MB | kompromis metryk | Najlepszy wariant zależy od metryki, co wymaga osobnego omówienia wydajności i efektywności. |
| http-fanout-stress | scenario-03-http-fanout | servlet-virtual-native 319.1 req/s | servlet-virtual-native 419.7 ms | servlet-platform-native 83.76 MB | kompromis metryk | Throughput i p95 wspierają wniosek o przewadze VT/reactive, ale RSS może wskazywać inny wariant, szczególnie w Native Image. |
| cpu-control | scenario-04-cpu-bound | servlet-virtual-jvm 1.126 req/s | servlet-virtual-jvm 916.2 ms | reactive-native 59.53 MB | kompromis metryk | Najlepszy wariant zależy od metryki, co wymaga osobnego omówienia wydajności i efektywności. |
| memory-bound | scenario-05-memory-bound | servlet-virtual-jvm 93.00 req/s | servlet-virtual-jvm 177.0 ms | servlet-platform-native 140.2 MB | kompromis metryk | Wynik należy omawiać jako kompromis między przepustowością, opóźnieniami i RSS, a nie jako pojedynczy ranking technologii. |
| mixed-baseline | scenario-06-mixed-workload | servlet-virtual-native 91.26 req/s | servlet-platform-native 410.5 ms | reactive-native 102.1 MB | kompromis metryk | Scenariusz miesza mechanizmy, dlatego różne metryki mogą wskazywać różne warianty. |
| mixed-stress | scenario-06-mixed-workload | servlet-virtual-native 107.3 req/s | servlet-virtual-native 667.4 ms | reactive-native 114.8 MB | kompromis metryk | Scenariusz miesza mechanizmy, dlatego różne metryki mogą wskazywać różne warianty. |
| steady-state:scenario-03-http-fanout | scenario-03-http-fanout | reactive-jvm 290.6 req/s | reactive-jvm 103.6 ms | servlet-platform-native 30.37 MB | kompromis metryk | Dłuższy pomiar służy do weryfikacji, czy relacje z krótszych kampanii utrzymują się po rozgrzewce. |
| steady-state:scenario-04-cpu-bound | scenario-04-cpu-bound | servlet-virtual-jvm 1.129 req/s | servlet-virtual-jvm 914.1 ms | servlet-virtual-native 61.76 MB | kompromis metryk | Dłuższy pomiar służy do weryfikacji, czy relacje z krótszych kampanii utrzymują się po rozgrzewce. |
| steady-state:scenario-05-memory-bound | scenario-05-memory-bound | servlet-virtual-jvm 104.5 req/s | servlet-virtual-jvm 66.87 ms | servlet-virtual-native 141.2 MB | kompromis metryk | Dłuższy pomiar służy do weryfikacji, czy relacje z krótszych kampanii utrzymują się po rozgrzewce. |

## Short Vs Steady-State Comparison

| scenario | variant | short_source | steady_source | short_req_s | steady_req_s | steady_over_short | short_p95_ms | steady_p95_ms | interpretation |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| HTTP fan-out | servlet-platform-jvm | http-scaling (vus=25) | steady-state (vus=25) | 31.38 | 32.38 | 1.032x | 933.8 | 826.2 | Dłuższy pomiar potwierdza stabilność relacji z krótkiej serii. |
| HTTP fan-out | servlet-virtual-jvm | http-scaling (vus=25) | steady-state (vus=25) | 143.8 | 247.3 | 1.720x | 301.2 | 124.3 | Po dłuższej rozgrzewce wariant osiąga wyższą przepustowość niż w krótkiej serii kontrolnej. |
| HTTP fan-out | reactive-jvm | http-scaling (vus=25) | steady-state (vus=25) | 150.8 | 290.6 | 1.927x | 289.1 | 103.6 | Po dłuższej rozgrzewce wariant osiąga wyższą przepustowość niż w krótkiej serii kontrolnej. |
| CPU-bound | servlet-platform-jvm | cpu-control | steady-state (vus=1) | 1.123 | 1.128 | 1.005x | 916.9 | 914.7 | Dłuższy pomiar potwierdza stabilną kontrolę CPU-bound. |
| CPU-bound | servlet-virtual-jvm | cpu-control | steady-state (vus=1) | 1.126 | 1.129 | 1.003x | 916.2 | 914.1 | Dłuższy pomiar potwierdza stabilną kontrolę CPU-bound. |
| CPU-bound | reactive-jvm | cpu-control | steady-state (vus=1) | 1.123 | 1.128 | 1.004x | 918.5 | 914.3 | Dłuższy pomiar potwierdza stabilną kontrolę CPU-bound. |
| CPU-bound | servlet-platform-native | cpu-control | steady-state (vus=1) | 0.964 | 0.962 | 0.997x | 1060 | 1063 | Dłuższy pomiar potwierdza stabilną kontrolę CPU-bound. |
| CPU-bound | servlet-virtual-native | cpu-control | steady-state (vus=1) | 0.980 | 0.979 | 0.999x | 1045 | 1046 | Dłuższy pomiar potwierdza stabilną kontrolę CPU-bound. |
| CPU-bound | reactive-native | cpu-control | steady-state (vus=1) | 0.961 | 0.960 | 0.998x | 1063 | 1067 | Dłuższy pomiar potwierdza stabilną kontrolę CPU-bound. |
| Memory-bound | servlet-platform-jvm | memory-control (vus=5) | steady-state (vus=5) | 71.77 | 76.38 | 1.064x | 109.1 | 99.97 | Dłuższy pomiar potwierdza poziom z krótkiej serii dla tego wariantu. |
| Memory-bound | servlet-virtual-jvm | memory-control (vus=5) | steady-state (vus=5) | 89.21 | 104.5 | 1.172x | 100.8 | 66.87 | Dłuższa rozgrzewka poprawia wynik względem krótkiej serii, ale relacje między wariantami nadal wymagają interpretacji workloadu alokacyjnego. |
| Memory-bound | reactive-jvm | memory-control (vus=5) | steady-state (vus=5) | 57.01 | 69.90 | 1.226x | 176.6 | 133.6 | Dłuższa rozgrzewka poprawia wynik względem krótkiej serii, ale relacje między wariantami nadal wymagają interpretacji workloadu alokacyjnego. |

## Safe Claims For Thesis

| topic | evidence | safe_claim | avoid_claim | why |
| --- | --- | --- | --- | --- |
| Native Image i startup | Ready speedup 15.77x-16.20x; RSS reduction 3.770x-4.293x. | W badanej konfiguracji Native Image wyraźnie skracał czas gotowości i zmniejszał początkowy RSS. | Native Image zawsze jest szybszy i zużywa mniej pamięci. | Dane dotyczą startupu; throughput usług długotrwałych jest zależny od workloadu. |
| VT w DB I/O | DB scarcity VT/platform JVM 1.894x; db-thread-scaling 5=3.663x, 10=1.843x, 20=0.949x, 40=0.938x. | Wątki wirtualne pomagały w DB I/O wtedy, gdy ograniczeniem była liczba platformowych workerów. | Wątki wirtualne zawsze przyspieszają operacje bazodanowe. | Po zwiększeniu workerów lub przy ograniczeniu puli DB przewaga zanikała. |
| Reactive w I/O | Reactive/platform JVM: DB scarcity 1.679x, HTTP stress 4.984x. | Model reaktywny był konkurencyjny w wybranych scenariuszach oczekiwania, szczególnie HTTP fan-out. | Reactive jest zawsze lepszy od servlet/VT. | W DB baseline reactive był wolniejszy od wariantów servletowych. |
| HTTP fan-out | HTTP stress VT/platform JVM 7.271x, reactive/platform JVM 4.984x; steady-state ratios include 8.975x. | HTTP fan-out był najczytelniejszym scenariuszem przewagi VT i reactive nad platform threads. | HTTP zawsze będzie szybszy na reactive albo VT. | Wniosek zależy od kontrolowanego opóźnienia upstream i liczby równoległych operacji oczekujących. |
| CPU-bound | CPU-control VT/platform JVM 1.003x, reactive/platform JVM 1.000x. | W scenariuszu CPU-bound model współbieżności nie zmieniał istotnie przepustowości. | VT lub reactive przyspieszają obliczenia CPU. | Liczba wątków nie zwiększa limitu CPU dostępnego dla procesu. |
| Memory-bound | Native/JVM memory-bound platform 0.306x; steady-state 0.263x. | W workloadzie pamięciowym JVM/JIT uzyskał wyższy throughput niż Native Image. | Native Image ma zawsze mniejsze koszty pamięciowe w pracy ustalonej. | Początkowy RSS i throughput alokacyjny mierzą inne aspekty efektywności. |
| Mixed workload | VT/platform JVM=1.162x, VT/platform native=1.349x | Scenariusz mieszany pokazuje kompromisy między throughput, opóźnieniami i RSS, a nie pojedynczą przewagę technologii. | Mixed workload jednoznacznie dowodzi przewagi jednego wariantu. | Scenariusz łączy kilka mechanizmów i w części metryk wskazuje różne warianty. |
| Pinning | Pinning summary should be treated as an additional experiment, not a main throughput benchmark. | Eksperyment pinning można opisać jako dodatkową kontrolę ryzyka VT, z ostrożnym zakresem wnioskowania. | Kampania pinning ilościowo potwierdza skalę przypinania w całym systemie. | Siła wniosku zależy od poprawnych zdarzeń JFR i reprezentatywności ścieżki synchronizacji. |

## Limitations And Threats To Validity

| area | evidence | effect | recommended_wording |
| --- | --- | --- | --- |
| Zakres środowiska | Kampania pochodzi z jednego kontrolowanego środowiska pomiarowego. | Wyników nie należy automatycznie przenosić na inne konfiguracje CPU, pamięci, bazy danych lub sieci. | Wnioski odnoszą się do przyjętego środowiska, limitów zasobów i implementacji eksperymentalnej. |
| Liczba powtórzeń | Większość mierzonych serii ma trzy powtórzenia na wariant; startup-control ma pięć powtórzeń. | Wyniki są wystarczające do analizy porównawczej, ale nie zastępują pełnej analizy statystycznej wielu niezależnych dni pomiarowych. | Interpretację oparto na średnich, medianach, CV oraz kontrolach mechanizmu. |
| Porównanie reactive i servlet | Reactive używa WebFlux/R2DBC, a servlet używa Spring MVC/JDBC. | Porównanie obejmuje konkretną implementację stosów, nie abstrakcyjny model pozbawiony narzutu bibliotek. | Wariant reaktywny należy interpretować jako implementację WebFlux/R2DBC w tym systemie. |
| RSS w scenariuszu mixed | Quality notes wskazują małą liczbę próbek RSS dla szybkich przebiegów native mixed. | RSS mixed powinien być metryką pomocniczą, nie głównym dowodem footprintu. | Dla footprintu główny nacisk położono na startup RSS i steady-state RSS. |
| Memory-bound | Memory-control pokazuje brak przewagi VT przy VUS=1 i przewagę przy większej współbieżności. | Przyczyny przewagi VT nie można przypisać bezpośrednio samej pracy pamięciowej. | Wynik memory-bound wymaga interpretacji przez kolejki, planowanie i potencjalne efekty GC. |
| Startup Native Image | Część wariantów natywnych ma wysoką zmienność czasu gotowości lub początkowego RSS. | W tekście pracy należy opierać się na medianie i zaznaczyć wpływ stanu hosta/cache. | Uwzględnić jako zastrzeżenie przy interpretacji odpowiadającej sekcji wyników. |
| Pierwsze powtórzenie startup | Pierwszy repeat RSS wariantów natywnych różni się od mediany kolejnych powtórzeń. | Pierwszy start warto interpretować jako osobną obserwację zimnego środowiska. | Uwzględnić jako zastrzeżenie przy interpretacji odpowiadającej sekcji wyników. |
| Mixed workload RSS | Szybkie przebiegi mixed-native mają małą liczbę próbek RSS. | RSS w scenariuszu mixed należy traktować pomocniczo, a nie jako główny dowód footprintu. | Uwzględnić jako zastrzeżenie przy interpretacji odpowiadającej sekcji wyników. |
| HTTP steady-state reactive-native | Reactive-native w HTTP steady-state ma wysoką zmienność przepustowości. | Ten wariant warto opisać ostrożnie; stabilniejszy jest wniosek o przewadze VT/reactive nad platform. | Uwzględnić jako zastrzeżenie przy interpretacji odpowiadającej sekcji wyników. |

## Draft Thesis Paragraphs

### 7.2 Zimny start: gotowy akapit wynikowy

W scenariuszu zimnego startu warianty GraalVM Native Image osiągały gotowość znacznie szybciej niż odpowiadające im warianty JVM/JIT. Stosunek mediany czasu gotowości JVM do Native Image wynosił odpowiednio 15.77x dla wariantu z wątkami platformowymi, 14.93x dla wariantu z wątkami wirtualnymi oraz 16.20x dla wariantu reaktywnego. Wynik ten jest spójny z oczekiwanym efektem kompilacji AOT, ponieważ w fazie uruchomienia ograniczony zostaje koszt ładowania klas, startu JVM i początkowej kompilacji kodu.

### 7.5 DB I/O: akapit łączący scarcity i kontrole

Najbardziej jednoznaczny efekt wątków wirtualnych w scenariuszu dostępu do bazy danych wystąpił w serii ograniczonej współbieżności. W tej konfiguracji przepustowość wariantu virtual była względem platform wyższa o 1.894x na JVM oraz 1.930x w Native Image. Kontrola skalowania workerów wskazuje jednak, że przewaga ta była zależna od ograniczenia liczby wątków platformowych: 5=3.663x, 10=1.843x, 20=0.949x, 40=0.938x.

### 7.4 HTTP fan-out: akapit wynikowy dla network-bound

Scenariusz HTTP fan-out pod wysokim obciążeniem najczytelniej pokazał korzyści modeli umożliwiających obsługę wielu operacji oczekujących. Wariant virtual na JVM uzyskał 7.271x przepustowości wariantu platformowego, a wariant reaktywny 4.984x. W pomiarze steady-state relacje te pozostały wysokie: 7.637x dla virtual/platform JVM oraz 8.975x dla reactive/platform JVM.

### 7.6 CPU-bound: akapit kontroli negatywnej

W scenariuszu CPU-bound różnice między modelami współbieżności były pomijalne. W serii kontrolnej stosunek przepustowości virtual/platform na JVM wyniósł 1.003x, a reactive/platform 1.000x. Oznacza to, że w badanym obciążeniu liczba i typ wątków nie zwiększały dostępnej mocy obliczeniowej CPU.

### 7.9 Memory-bound: akapit ostrożnej interpretacji

Scenariusz memory-bound wymaga ostrożnej interpretacji, ponieważ łączy koszt alokacji, przetwarzania struktur danych oraz zachowanie runtime. Warianty JVM/JIT uzyskały wyższą przepustowość niż odpowiadające im warianty Native Image; relacja native/JVM dla wariantu platform wyniosła 0.306x, a w steady-state 0.263x. Jednocześnie przewaga VT nad platform pojawiała się dopiero przy współbieżności, dlatego nie należy interpretować jej jako bezpośredniego przyspieszenia pracy pamięciowej.

### 8.3 Native Image w usługach długotrwałych: akapit dyskusji

Wyniki wskazują, że korzyści GraalVM Native Image były najbardziej jednoznaczne w fazie startu aplikacji i początkowego zużycia RSS. W pracy ustalonej wpływ kompilacji AOT zależał od charakteru obciążenia: w scenariuszach CPU-bound i memory-bound warianty JVM/JIT uzyskiwały wyższą przepustowość, podczas gdy w scenariuszu mixed część wariantów natywnych pozostawała konkurencyjna. Wniosek ten przemawia za rozdzieleniem analizy krótkotrwałego uruchomienia od analizy usług długotrwałych.

### 8.4-8.5 Modele współbieżności: akapit dyskusji

Wątki wirtualne i model reaktywny były najkorzystniejsze w scenariuszach zdominowanych oczekiwaniem, szczególnie wtedy, gdy klasyczny model blokujący wiązał ograniczoną pulę workerów przez czas oczekiwania na DB lub upstream HTTP. Wyniki kontroli DB pokazują jednak, że przewaga zanikała po zmianie wąskiego gardła na pulę połączeń lub po zwiększeniu liczby workerów platformowych. Oznacza to, że przewaga modeli współbieżności nie jest cechą uniwersalną, lecz zależy od dominującego zasobu.

### 8.10 Ograniczenia: akapit trafności wyników

Interpretacja wyników wymaga uwzględnienia ograniczeń kampanii. Raport jakości wskazuje ostrzeżenia dotyczące zmienności startup wariantów Native Image, małej liczby próbek RSS w szybkich przebiegach mixed-native oraz wysokiej zmienności throughput reactive-native w HTTP steady-state. Ostrzeżenia te nie unieważniają głównych wniosków, ale zawężają zakres interpretacji wybranych metryk i uzasadniają ostrożne formułowanie twierdzeń.


## Recommended Thesis Material

| material | recommendation | reason |
| --- | --- | --- |
| baseline: scenario-01..06 | pokazać w głównym tekście | Podstawowa macierz porównawcza JVM/native oraz platform/virtual/reactive. |
| startup-summary + startup-control | pokazać w głównym tekście | Najczytelniejszy wynik Native Image: krótszy czas gotowości i niższy początkowy RSS. |
| db-thread-scarcity | pokazać w głównym tekście | Izoluje warunki, w których blokujące DB I/O ogranicza pula platformowych workerów. |
| db-thread-scaling + db-pool-scaling | pokazać w dyskusji wyników | Wyjaśnia, kiedy przewaga virtual/reactive wynika z workerów, a kiedy zanika przez DB pool. |
| http-fanout-stress + http-scaling | pokazać w głównym tekście | Najmocniej pokazuje wpływ modeli współbieżności w obciążeniu zdominowanym oczekiwaniem HTTP. |
| cpu-control + steady-state CPU | pokazać syntetycznie | Kontrola negatywna: modele współbieżności nie zwiększają dostępnej mocy CPU. |
| memory-bound + memory-control + steady-state memory | pokazać w głównym tekście i omówić ostrożnie | Pokazuje przewagę JVM/JIT nad Native Image oraz nieoczekiwaną przewagę VT pod współbieżnością. |
| steady-state HTTP/CPU/memory | pokazać jako kontrolę usług długotrwałych | Sprawdza, czy główne zależności utrzymują się po 120s rozgrzewki i 300s pomiaru. |
| mixed-baseline + mixed-stress | pokazać syntetycznie | Scenariusz realistyczny jest pomocniczy, bo łączy kilka mechanizmów naraz. |
| JMH | krótka wzmianka, pełna tabela w załączniku | Referencja dla czystej pracy CPU, ale nie zastępuje testu aplikacyjnego. |
| pinning | załącznik albo eksperyment dodatkowy | Java 21 legacy probe potwierdza pinning dla sync-bad, a Java 25 pozostaje bez zdarzeń dla synchronizacji. |
| calibration, runs.csv, raw logs | nie eksponować w głównym tekście | Artefakty odtwarzalności i kontroli jakości, nie właściwe wyniki badawcze. |

## Steady-State Ratios

| scenario | relation | metric | value | interpretation |
| --- | --- | --- | --- | --- |
| scenario-03-http-fanout | virtual/platform JVM | req_s_avg | 7.637x | Przewaga utrzymuje się w dłuższym pomiarze HTTP, więc nie wynika wyłącznie z krótkiej rozgrzewki. |
| scenario-03-http-fanout | reactive/platform JVM | req_s_avg | 8.975x | Przewaga utrzymuje się w dłuższym pomiarze HTTP, więc nie wynika wyłącznie z krótkiej rozgrzewki. |
| scenario-03-http-fanout | virtual/platform native | req_s_avg | 6.686x | Przewaga utrzymuje się w dłuższym pomiarze HTTP, więc nie wynika wyłącznie z krótkiej rozgrzewki. |
| scenario-03-http-fanout | reactive/platform native | req_s_avg | 6.450x | Przewaga utrzymuje się w dłuższym pomiarze HTTP, więc nie wynika wyłącznie z krótkiej rozgrzewki. |
| scenario-03-http-fanout | native/JVM platform | req_s_avg | 0.989x | Wynik jest zbliżony; steady-state ogranicza interpretację przewagi w tej relacji. |
| scenario-03-http-fanout | native/JVM virtual | req_s_avg | 0.866x | W dłuższym pomiarze relacja wypada słabiej niż wariant odniesienia. |
| scenario-03-http-fanout | native/JVM reactive | req_s_avg | 0.711x | W dłuższym pomiarze relacja wypada słabiej niż wariant odniesienia. |
| scenario-04-cpu-bound | virtual/platform JVM | req_s_avg | 1.001x | Wynik bliski 1.0x potwierdza, że model współbieżności nie zwiększa dostępnej mocy CPU. |
| scenario-04-cpu-bound | reactive/platform JVM | req_s_avg | 1.000x | Wynik bliski 1.0x potwierdza, że model współbieżności nie zwiększa dostępnej mocy CPU. |
| scenario-04-cpu-bound | virtual/platform native | req_s_avg | 1.018x | Wynik bliski 1.0x potwierdza, że model współbieżności nie zwiększa dostępnej mocy CPU. |
| scenario-04-cpu-bound | reactive/platform native | req_s_avg | 0.998x | Wynik bliski 1.0x potwierdza, że model współbieżności nie zwiększa dostępnej mocy CPU. |
| scenario-04-cpu-bound | native/JVM platform | req_s_avg | 0.852x | Native Image pozostaje wolniejszy od JVM/JIT w pracy procesorowej. |
| scenario-04-cpu-bound | native/JVM virtual | req_s_avg | 0.867x | Native Image pozostaje wolniejszy od JVM/JIT w pracy procesorowej. |
| scenario-04-cpu-bound | native/JVM reactive | req_s_avg | 0.851x | Native Image pozostaje wolniejszy od JVM/JIT w pracy procesorowej. |
| scenario-05-memory-bound | virtual/platform JVM | req_s_avg | 1.369x | Przewaga VT utrzymuje się także po dłuższej rozgrzewce, ale nie wynika bezpośrednio z większej mocy pamięciowej. |
| scenario-05-memory-bound | reactive/platform JVM | req_s_avg | 0.915x | Wynik jest zbliżony i nie powinien być traktowany jako wyraźna przewaga. |
| scenario-05-memory-bound | virtual/platform native | req_s_avg | 1.719x | Przewaga VT utrzymuje się także po dłuższej rozgrzewce, ale nie wynika bezpośrednio z większej mocy pamięciowej. |
| scenario-05-memory-bound | reactive/platform native | req_s_avg | 1.022x | Wynik jest zbliżony i nie powinien być traktowany jako wyraźna przewaga. |
| scenario-05-memory-bound | native/JVM platform | req_s_avg | 0.263x | Dłuższy pomiar potwierdza przewagę JVM/JIT w obciążeniu alokacyjnym. |
| scenario-05-memory-bound | native/JVM virtual | req_s_avg | 0.331x | Dłuższy pomiar potwierdza przewagę JVM/JIT w obciążeniu alokacyjnym. |
| scenario-05-memory-bound | native/JVM reactive | req_s_avg | 0.294x | Dłuższy pomiar potwierdza przewagę JVM/JIT w obciążeniu alokacyjnym. |

## Mechanism Notes

| control | observed_signal | interpretation |
| --- | --- | --- |
| startup-control | platform ready=15.28x; virtual ready=15.45x; reactive ready=16.22x; platform RSS=3.785x; virtual RSS=3.662x; reactive RSS=4.209x | Kontrola z pięcioma powtórzeniami potwierdza przewagę Native Image w czasie gotowości i początkowym RSS. |
| db-thread-scaling | 5=3.663x, 10=1.843x, 20=0.949x, 40=0.938x | Przewaga VT jest największa przy małej liczbie workerów i znika po usunięciu tego ograniczenia. |
| db-pool-scaling | 5=0.988x, 10=0.981x, 20=0.935x | Gdy wspólnym ograniczeniem jest pula DB, zmiana modelu wątków nie daje trwałej przewagi. |
| http-scaling | VT/platform: 10=2.988x, 25=4.582x, 50=5.122x; reactive/platform: 10=3.267x, 25=4.807x, 50=5.011x | Platformowy wariant nasyca się przy blokującym oczekiwaniu HTTP, natomiast VT i reactive utrzymują większą przepustowość. |
| memory-control | 1=1.001x, 2=1.356x, 5=1.243x, 10=1.410x | Przy VUS=1 VT i platform są praktycznie równe; przewaga VT pojawia się dopiero przy współbieżności. |
| steady-state | HTTP VT/platform JVM=7.637x, HTTP reactive/platform JVM=8.975x, CPU VT/platform JVM=1.001x, memory native/JVM platform=0.263x, memory VT/platform JVM=1.369x | Dłuższa rozgrzewka i pomiar nie unieważniają głównych wniosków z kampanii bazowych i kontrolnych. |

## Quality Notes

| area | finding | consequence |
| --- | --- | --- |
| Startup Native Image | Część wariantów natywnych ma wysoką zmienność czasu gotowości lub początkowego RSS. | W tekście pracy należy opierać się na medianie i zaznaczyć wpływ stanu hosta/cache. |
| Pierwsze powtórzenie startup | Pierwszy repeat RSS wariantów natywnych różni się od mediany kolejnych powtórzeń. | Pierwszy start warto interpretować jako osobną obserwację zimnego środowiska. |
| Mixed workload RSS | Szybkie przebiegi mixed-native mają małą liczbę próbek RSS. | RSS w scenariuszu mixed należy traktować pomocniczo, a nie jako główny dowód footprintu. |
| HTTP steady-state reactive-native | Reactive-native w HTTP steady-state ma wysoką zmienność przepustowości. | Ten wariant warto opisać ostrożnie; stabilniejszy jest wniosek o przewadze VT/reactive nad platform. |

## Recommended Figures For Thesis

| figure | recommended_use | reason |
| --- | --- | --- |
| figures/startup-ready.svg | główny tekst | Najczytelniejszy wykres czasu gotowości. |
| figures/startup-rss.svg | główny tekst | Najczytelniejszy wykres początkowego footprintu RSS. |
| figures/db-thread-scarcity-throughput.svg | główny tekst | Pokazuje przewagę VT/reactive przy ograniczonej puli workerów. |
| figures/db-thread-scarcity-p95.svg | główny tekst | Uzupełnia throughput o percentyl opóźnień. |
| figures/http-fanout-stress-throughput.svg | główny tekst | Najmocniejszy wykres network-bound pod wysokim obciążeniem. |
| figures/http-fanout-stress-p95.svg | główny tekst | Pokazuje koszt opóźnień platformowego wariantu HTTP. |
| figures/cpu-control-throughput.svg | główny tekst | Kontrola negatywna dla modeli współbieżności w CPU-bound. |
| figures/memory-bound-throughput.svg | główny tekst | Pokazuje przewagę JVM/JIT nad Native Image w workloadzie alokacyjnym. |
| figures/steady-state-http-throughput.svg | główny tekst lub dyskusja | Pokazuje, że wniosek HTTP utrzymuje się po dłuższej rozgrzewce. |
| figures/steady-state-cpu-throughput.svg | dyskusja | Potwierdza neutralność VT/reactive w CPU-bound po dłuższym pomiarze. |
| figures/steady-state-memory-throughput.svg | dyskusja | Potwierdza wniosek o memory-bound po dłuższej pracy. |
| figures/ratio-virtual-reactive-vs-platform-dla-i-o.svg | podsumowanie wyników | Syntetyzuje najważniejsze przewagi w I/O. |
| figures/ratio-cpu-i-memory-trade-offs.svg | podsumowanie wyników | Syntetyzuje ograniczenia VT i Native Image poza I/O. |


## Figures

### Zimny start: czas gotowości

Kampania bazowa; scenariusz 01 - zimny start; mediana z powtórzeń

![Zimny start: czas gotowości](figures/startup-ready.svg)

### Zimny start: czas gotowości: rozrzut powtórzeń

Kampania bazowa; scenariusz 01 - zimny start; średnia i rozrzut z powtórzeń

![Zimny start: czas gotowości: rozrzut powtórzeń](figures/startup-ready-repeats.svg)

### Zimny start: RSS po pierwszym żądaniu

Kampania bazowa; scenariusz 01 - zimny start; mediana z powtórzeń

![Zimny start: RSS po pierwszym żądaniu](figures/startup-rss.svg)

### Zimny start: RSS po pierwszym żądaniu: rozrzut powtórzeń

Kampania bazowa; scenariusz 01 - zimny start; średnia i rozrzut z powtórzeń

![Zimny start: RSS po pierwszym żądaniu: rozrzut powtórzeń](figures/startup-rss-repeats.svg)

### BD we/wy w kampanii bazowej: przepustowość

Kampania bazowa; scenariusz 02 - BD we/wy; średnia z powtórzeń

![BD we/wy w kampanii bazowej: przepustowość](figures/db-baseline-throughput.svg)

### BD we/wy w kampanii bazowej: przepustowość: rozrzut powtórzeń

Kampania bazowa; scenariusz 02 - BD we/wy; średnia i rozrzut z powtórzeń

![BD we/wy w kampanii bazowej: przepustowość: rozrzut powtórzeń](figures/db-baseline-throughput-repeats.svg)

### BD we/wy: przepustowość przy ograniczonej liczbie wątków obsługi

Kampania kontrolna ograniczonej liczby wątków obsługi; scenariusz 02 - BD we/wy; średnia z powtórzeń

![BD we/wy: przepustowość przy ograniczonej liczbie wątków obsługi](figures/db-thread-scarcity-throughput.svg)

### BD we/wy: przepustowość przy ograniczonej liczbie wątków obsługi: rozrzut powtórzeń

Kampania kontrolna ograniczonej liczby wątków obsługi; scenariusz 02 - BD we/wy; średnia i rozrzut z powtórzeń

![BD we/wy: przepustowość przy ograniczonej liczbie wątków obsługi: rozrzut powtórzeń](figures/db-thread-scarcity-throughput-repeats.svg)

### BD we/wy: p95 opóźnień przy ograniczonej liczbie wątków obsługi

Kampania kontrolna ograniczonej liczby wątków obsługi; scenariusz 02 - BD we/wy; średnia z powtórzeń

![BD we/wy: p95 opóźnień przy ograniczonej liczbie wątków obsługi](figures/db-thread-scarcity-p95.svg)

### BD we/wy: p95 opóźnień przy ograniczonej liczbie wątków obsługi: rozrzut powtórzeń

Kampania kontrolna ograniczonej liczby wątków obsługi; scenariusz 02 - BD we/wy; średnia i rozrzut z powtórzeń

![BD we/wy: p95 opóźnień przy ograniczonej liczbie wątków obsługi: rozrzut powtórzeń](figures/db-thread-scarcity-p95-repeats.svg)

### Komunikacja HTTP w kampanii bazowej: przepustowość

Kampania bazowa; scenariusz 03 - komunikacja HTTP; średnia z powtórzeń

![Komunikacja HTTP w kampanii bazowej: przepustowość](figures/http-baseline-throughput.svg)

### Komunikacja HTTP w kampanii bazowej: przepustowość: rozrzut powtórzeń

Kampania bazowa; scenariusz 03 - komunikacja HTTP; średnia i rozrzut z powtórzeń

![Komunikacja HTTP w kampanii bazowej: przepustowość: rozrzut powtórzeń](figures/http-baseline-throughput-repeats.svg)

### Komunikacja HTTP pod wysokim obciążeniem: przepustowość

Kampania wysokiego obciążenia; scenariusz 03 - komunikacja HTTP; średnia z powtórzeń

![Komunikacja HTTP pod wysokim obciążeniem: przepustowość](figures/http-fanout-stress-throughput.svg)

### Komunikacja HTTP pod wysokim obciążeniem: przepustowość: rozrzut powtórzeń

Kampania wysokiego obciążenia; scenariusz 03 - komunikacja HTTP; średnia i rozrzut z powtórzeń

![Komunikacja HTTP pod wysokim obciążeniem: przepustowość: rozrzut powtórzeń](figures/http-fanout-stress-throughput-repeats.svg)

### Komunikacja HTTP pod wysokim obciążeniem: p95 opóźnień

Kampania wysokiego obciążenia; scenariusz 03 - komunikacja HTTP; średnia z powtórzeń

![Komunikacja HTTP pod wysokim obciążeniem: p95 opóźnień](figures/http-fanout-stress-p95.svg)

### Komunikacja HTTP pod wysokim obciążeniem: p95 opóźnień: rozrzut powtórzeń

Kampania wysokiego obciążenia; scenariusz 03 - komunikacja HTTP; średnia i rozrzut z powtórzeń

![Komunikacja HTTP pod wysokim obciążeniem: p95 opóźnień: rozrzut powtórzeń](figures/http-fanout-stress-p95-repeats.svg)

### Scenariusz procesorowy w kampanii bazowej: przepustowość

Kampania bazowa; scenariusz 04 - scenariusz procesorowy; średnia z powtórzeń

![Scenariusz procesorowy w kampanii bazowej: przepustowość](figures/cpu-baseline-throughput.svg)

### Scenariusz procesorowy w kampanii bazowej: przepustowość: rozrzut powtórzeń

Kampania bazowa; scenariusz 04 - scenariusz procesorowy; średnia i rozrzut z powtórzeń

![Scenariusz procesorowy w kampanii bazowej: przepustowość: rozrzut powtórzeń](figures/cpu-baseline-throughput-repeats.svg)

### Kontrola scenariusza procesorowego: przepustowość

Kampania kontrolna scenariusza procesorowego; scenariusz 04 - scenariusz procesorowy; średnia z powtórzeń

![Kontrola scenariusza procesorowego: przepustowość](figures/cpu-control-throughput.svg)

### Kontrola scenariusza procesorowego: przepustowość: rozrzut powtórzeń

Kampania kontrolna scenariusza procesorowego; scenariusz 04 - scenariusz procesorowy; średnia i rozrzut z powtórzeń

![Kontrola scenariusza procesorowego: przepustowość: rozrzut powtórzeń](figures/cpu-control-throughput-repeats.svg)

### Scenariusz pamięciowy w kampanii bazowej: przepustowość

Kampania bazowa; scenariusz 05 - scenariusz pamięciowy; średnia z powtórzeń

![Scenariusz pamięciowy w kampanii bazowej: przepustowość](figures/memory-bound-throughput.svg)

### Scenariusz pamięciowy w kampanii bazowej: przepustowość: rozrzut powtórzeń

Kampania bazowa; scenariusz 05 - scenariusz pamięciowy; średnia i rozrzut z powtórzeń

![Scenariusz pamięciowy w kampanii bazowej: przepustowość: rozrzut powtórzeń](figures/memory-bound-throughput-repeats.svg)

### Scenariusz pamięciowy w kampanii bazowej: RSS

Kampania bazowa; scenariusz 05 - scenariusz pamięciowy; średnia z powtórzeń

![Scenariusz pamięciowy w kampanii bazowej: RSS](figures/memory-bound-rss.svg)

### Scenariusz pamięciowy w kampanii bazowej: RSS: rozrzut powtórzeń

Kampania bazowa; scenariusz 05 - scenariusz pamięciowy; średnia i rozrzut z powtórzeń

![Scenariusz pamięciowy w kampanii bazowej: RSS: rozrzut powtórzeń](figures/memory-bound-rss-repeats.svg)

### Scenariusz mieszany w kampanii bazowej: przepustowość

Kampania bazowa; scenariusz 06 - scenariusz mieszany; średnia z powtórzeń

![Scenariusz mieszany w kampanii bazowej: przepustowość](figures/mixed-baseline-throughput.svg)

### Scenariusz mieszany w kampanii bazowej: przepustowość: rozrzut powtórzeń

Kampania bazowa; scenariusz 06 - scenariusz mieszany; średnia i rozrzut z powtórzeń

![Scenariusz mieszany w kampanii bazowej: przepustowość: rozrzut powtórzeń](figures/mixed-baseline-throughput-repeats.svg)

### Scenariusz mieszany pod wysokim obciążeniem: przepustowość

Kampania wysokiego obciążenia; scenariusz 06 - scenariusz mieszany; średnia z powtórzeń

![Scenariusz mieszany pod wysokim obciążeniem: przepustowość](figures/mixed-stress-throughput.svg)

### Scenariusz mieszany pod wysokim obciążeniem: przepustowość: rozrzut powtórzeń

Kampania wysokiego obciążenia; scenariusz 06 - scenariusz mieszany; średnia i rozrzut z powtórzeń

![Scenariusz mieszany pod wysokim obciążeniem: przepustowość: rozrzut powtórzeń](figures/mixed-stress-throughput-repeats.svg)

### Komunikacja HTTP w kampanii pracy długotrwałej: przepustowość

Kampania pracy długotrwałej; scenariusz 03 - komunikacja HTTP; średnia z powtórzeń

![Komunikacja HTTP w kampanii pracy długotrwałej: przepustowość](figures/steady-state-http-throughput.svg)

### Komunikacja HTTP w kampanii pracy długotrwałej: przepustowość: rozrzut powtórzeń

Kampania pracy długotrwałej; scenariusz 03 - komunikacja HTTP; średnia i rozrzut z powtórzeń

![Komunikacja HTTP w kampanii pracy długotrwałej: przepustowość: rozrzut powtórzeń](figures/steady-state-http-throughput-repeats.svg)

### Komunikacja HTTP w kampanii pracy długotrwałej: p95 opóźnień

Kampania pracy długotrwałej; scenariusz 03 - komunikacja HTTP; średnia z powtórzeń

![Komunikacja HTTP w kampanii pracy długotrwałej: p95 opóźnień](figures/steady-state-http-p95.svg)

### Komunikacja HTTP w kampanii pracy długotrwałej: p95 opóźnień: rozrzut powtórzeń

Kampania pracy długotrwałej; scenariusz 03 - komunikacja HTTP; średnia i rozrzut z powtórzeń

![Komunikacja HTTP w kampanii pracy długotrwałej: p95 opóźnień: rozrzut powtórzeń](figures/steady-state-http-p95-repeats.svg)

### Scenariusz procesorowy w kampanii pracy długotrwałej: przepustowość

Kampania pracy długotrwałej; scenariusz 04 - scenariusz procesorowy; średnia z powtórzeń

![Scenariusz procesorowy w kampanii pracy długotrwałej: przepustowość](figures/steady-state-cpu-throughput.svg)

### Scenariusz procesorowy w kampanii pracy długotrwałej: przepustowość: rozrzut powtórzeń

Kampania pracy długotrwałej; scenariusz 04 - scenariusz procesorowy; średnia i rozrzut z powtórzeń

![Scenariusz procesorowy w kampanii pracy długotrwałej: przepustowość: rozrzut powtórzeń](figures/steady-state-cpu-throughput-repeats.svg)

### Scenariusz pamięciowy w kampanii pracy długotrwałej: przepustowość

Kampania pracy długotrwałej; scenariusz 05 - scenariusz pamięciowy; średnia z powtórzeń

![Scenariusz pamięciowy w kampanii pracy długotrwałej: przepustowość](figures/steady-state-memory-throughput.svg)

### Scenariusz pamięciowy w kampanii pracy długotrwałej: przepustowość: rozrzut powtórzeń

Kampania pracy długotrwałej; scenariusz 05 - scenariusz pamięciowy; średnia i rozrzut z powtórzeń

![Scenariusz pamięciowy w kampanii pracy długotrwałej: przepustowość: rozrzut powtórzeń](figures/steady-state-memory-throughput-repeats.svg)

### Scenariusz pamięciowy w kampanii pracy długotrwałej: RSS

Kampania pracy długotrwałej; scenariusz 05 - scenariusz pamięciowy; średnia z powtórzeń

![Scenariusz pamięciowy w kampanii pracy długotrwałej: RSS](figures/steady-state-memory-rss.svg)

### Scenariusz pamięciowy w kampanii pracy długotrwałej: RSS: rozrzut powtórzeń

Kampania pracy długotrwałej; scenariusz 05 - scenariusz pamięciowy; średnia i rozrzut z powtórzeń

![Scenariusz pamięciowy w kampanii pracy długotrwałej: RSS: rozrzut powtórzeń](figures/steady-state-memory-rss-repeats.svg)

### BD we/wy: wpływ liczby wątków obsługi na przepustowość

Kampania kontrolna skalowania liczby wątków obsługi; scenariusz 02 - BD we/wy; średnia z powtórzeń

![BD we/wy: wpływ liczby wątków obsługi na przepustowość](figures/db-thread-scaling-throughput.svg)

### Komunikacja HTTP: wpływ liczby użytkowników wirtualnych na przepustowość

Kampania kontrolna skalowania komunikacji HTTP; scenariusz 03 - komunikacja HTTP; średnia z powtórzeń

![Komunikacja HTTP: wpływ liczby użytkowników wirtualnych na przepustowość](figures/http-scaling-throughput.svg)

### Ilorazy: zimny start i RSS dla GraalVM Native Image

Kampania bazowa; scenariusz 01 - zimny start; iloraz median z powtórzeń

![Ilorazy: zimny start i RSS dla GraalVM Native Image](figures/ratio-native-startup-i-rss.svg)

### Ilorazy: wątki wirtualne i model reaktywny względem platformowego dla we/wy

Kampania kontrolna oraz kampania wysokiego obciążenia; scenariusze 02-03 - BD we/wy i komunikacja HTTP; ilorazy średnich z powtórzeń

![Ilorazy: wątki wirtualne i model reaktywny względem platformowego dla we/wy](figures/ratio-virtual-reactive-vs-platform-dla-i-o.svg)

### Ilorazy: kompromisy scenariusza procesorowego i pamięciowego

Kampania kontrolna oraz kampania bazowa; scenariusze 04-05 - scenariusz procesorowy i scenariusz pamięciowy; ilorazy średnich z powtórzeń

![Ilorazy: kompromisy scenariusza procesorowego i pamięciowego](figures/ratio-cpu-i-memory-trade-offs.svg)

### BD we/wy: przepustowość względem RSS

Kampania kontrolna ograniczonej liczby wątków obsługi; scenariusz 02 - BD we/wy; średnia z powtórzeń

![BD we/wy: przepustowość względem RSS](figures/scatter-db-thread-scarcity-scenario-02-db-io.svg)

### Komunikacja HTTP: przepustowość względem RSS

Kampania wysokiego obciążenia; scenariusz 03 - komunikacja HTTP; średnia z powtórzeń

![Komunikacja HTTP: przepustowość względem RSS](figures/scatter-stress-scenario-03-http-fanout.svg)

### Scenariusz pamięciowy: przepustowość względem RSS

Kampania bazowa; scenariusz 05 - scenariusz pamięciowy; średnia z powtórzeń

![Scenariusz pamięciowy: przepustowość względem RSS](figures/scatter-baseline-scenario-05-memory-bound.svg)

### Scenariusz mieszany: przepustowość względem RSS

Kampania wysokiego obciążenia; scenariusz 06 - scenariusz mieszany; średnia z powtórzeń

![Scenariusz mieszany: przepustowość względem RSS](figures/scatter-stress-scenario-06-mixed-workload.svg)

## Thesis Tables

### startup-summary

| variant | repeats | ready avg ms | ready median ms | first req avg ms | first req median ms | first latency avg ms | rss avg MB | rss median MB | cv ready % | cv RSS % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| servlet-platform-jvm | 3 | 14523 | 14647 | 14610 | 14739 | 59.00 | 166.5 | 162.7 | 1.675 | 8.957 |
| servlet-virtual-jvm | 3 | 14045 | 14090 | 14135 | 14173 | 63.00 | 153.6 | 153.8 | 1.193 | 7.553 |
| reactive-jvm | 3 | 15099 | 15047 | 15176 | 15119 | 55.00 | 168.1 | 161.2 | 2.170 | 9.831 |
| servlet-platform-native | 3 | 1003 | 929.0 | 1060 | 985.0 | 34.00 | 56.09 | 43.16 | 12.95 | 39.95 |
| servlet-virtual-native | 3 | 1028 | 944.0 | 1084 | 1000 | 33.33 | 60.13 | 42.05 | 16.87 | 52.08 |
| reactive-native | 3 | 1063 | 929.0 | 1121 | 984.0 | 36.33 | 57.98 | 37.55 | 22.94 | 61.08 |

### db-baseline

| variant | repeats | ready ms | req/s | lat avg ms | lat p95 ms | fail % | checks % | rss avg MB | rss p95 MB | cpu avg % | cv req/s % | cv p95 % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| servlet-platform-jvm | 3 |  | 584.3 | 50.17 | 90.24 | 0.000 | 100.0 | 207.9 | 211.4 | 97.87 | 0.256 | 0.540 |
| servlet-virtual-jvm | 3 |  | 722.7 | 40.36 | 86.53 | 0.000 | 100.0 | 214.7 | 219.0 | 84.55 | 3.974 | 6.952 |
| reactive-jvm | 3 |  | 311.2 | 95.78 | 172.1 | 0.000 | 100.0 | 241.5 | 251.7 | 99.40 | 7.272 | 7.094 |
| servlet-platform-native | 3 |  | 696.6 | 41.88 | 73.98 | 0.000 | 100.0 | 54.73 | 95.84 | 91.75 | 0.145 | 0.939 |
| servlet-virtual-native | 3 |  | 688.4 | 42.29 | 68.16 | 0.000 | 100.0 | 50.73 | 85.44 | 80.98 | 0.965 | 0.634 |
| reactive-native | 3 |  | 422.8 | 70.00 | 96.90 | 0.000 | 100.0 | 85.47 | 103.3 | 101.4 | 0.490 | 1.069 |

### db-thread-scarcity

| variant | repeats | ready ms | req/s | lat avg ms | lat p95 ms | fail % | checks % | rss avg MB | rss p95 MB | cpu avg % | cv req/s % | cv p95 % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| servlet-platform-jvm | 3 |  | 192.7 | 258.5 | 296.7 | 0.000 | 100.0 | 209.9 | 211.9 | 25.17 | 0.112 | 0.317 |
| servlet-virtual-jvm | 3 |  | 364.9 | 136.1 | 284.5 | 0.000 | 100.0 | 220.3 | 221.3 | 56.12 | 1.043 | 0.890 |
| reactive-jvm | 3 |  | 323.5 | 153.6 | 230.6 | 0.000 | 100.0 | 246.6 | 250.7 | 70.46 | 1.117 | 2.529 |
| servlet-platform-native | 3 |  | 191.2 | 260.4 | 274.1 | 0.000 | 100.0 | 82.15 | 100.1 | 23.41 | 0.072 | 0.410 |
| servlet-virtual-native | 3 |  | 369.1 | 134.5 | 266.5 | 0.000 | 100.0 | 54.53 | 100.8 | 58.80 | 0.029 | 0.308 |
| reactive-native | 3 |  | 318.8 | 155.9 | 191.4 | 0.000 | 100.0 | 89.38 | 103.7 | 85.19 | 0.299 | 0.442 |

### http-fanout-baseline

| variant | repeats | ready ms | req/s | lat avg ms | lat p95 ms | fail % | checks % | rss avg MB | rss p95 MB | cpu avg % | cv req/s % | cv p95 % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| servlet-platform-jvm | 3 |  | 120.0 | 416.1 | 924.6 | 0.000 | 100.0 | 232.0 | 246.9 | 101.5 | 5.760 | 9.227 |
| servlet-virtual-jvm | 3 |  | 147.1 | 339.2 | 648.9 | 0.000 | 100.0 | 258.0 | 272.6 | 100.5 | 0.640 | 8.290 |
| reactive-jvm | 3 |  | 131.9 | 378.5 | 776.6 | 0.000 | 100.0 | 279.4 | 302.7 | 101.5 | 3.549 | 0.431 |
| servlet-platform-native | 3 |  | 261.7 | 190.3 | 323.7 | 0.000 | 100.0 | 77.64 | 104.9 | 96.21 | 0.396 | 2.012 |
| servlet-virtual-native | 3 |  | 314.1 | 158.6 | 234.4 | 0.000 | 100.0 | 171.1 | 224.4 | 96.81 | 2.976 | 6.388 |
| reactive-native | 3 |  | 256.0 | 194.8 | 354.1 | 0.000 | 100.0 | 197.2 | 251.7 | 99.53 | 0.978 | 0.300 |

### http-fanout-stress

| variant | repeats | ready ms | req/s | lat avg ms | lat p95 ms | fail % | checks % | rss avg MB | rss p95 MB | cpu avg % | cv req/s % | cv p95 % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| servlet-platform-jvm | 3 |  | 31.61 | 3110 | 4560 | 0.000 | 100.0 | 234.2 | 237.7 | 36.64 | 0.645 | 21.33 |
| servlet-virtual-jvm | 3 |  | 229.9 | 436.0 | 837.7 | 0.000 | 100.0 | 329.0 | 348.0 | 100.6 | 8.204 | 7.067 |
| reactive-jvm | 3 |  | 157.6 | 633.7 | 1227 | 0.000 | 100.0 | 339.5 | 367.4 | 101.4 | 2.277 | 3.558 |
| servlet-platform-native | 3 |  | 32.08 | 3064 | 3352 | 0.000 | 100.0 | 83.76 | 105.8 | 15.82 | 0.025 | 0.647 |
| servlet-virtual-native | 3 |  | 319.1 | 312.5 | 419.7 | 0.000 | 100.0 | 242.2 | 293.4 | 99.95 | 0.808 | 1.329 |
| reactive-native | 3 |  | 225.9 | 442.4 | 719.1 | 0.000 | 100.0 | 166.9 | 243.0 | 100.6 | 4.169 | 3.542 |

### cpu-baseline

| variant | repeats | ready ms | req/s | lat avg ms | lat p95 ms | fail % | checks % | rss avg MB | rss p95 MB | cpu avg % | cv req/s % | cv p95 % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| servlet-platform-jvm | 3 |  | 1.122 | 890.6 | 930.9 | 0.000 | 100.0 | 162.4 | 162.8 | 99.30 | 0.503 | 2.014 |
| servlet-virtual-jvm | 3 |  | 1.121 | 891.8 | 918.1 | 0.000 | 100.0 | 166.4 | 168.7 | 99.71 | 0.637 | 0.351 |
| reactive-jvm | 3 |  | 1.123 | 890.0 | 915.8 | 0.000 | 100.0 | 173.6 | 174.0 | 100.1 | 0.195 | 0.183 |
| servlet-platform-native | 3 |  | 0.962 | 1039 | 1062 | 0.000 | 100.0 | 59.89 | 63.33 | 98.93 | 0.065 | 0.062 |
| servlet-virtual-native | 3 |  | 0.978 | 1022 | 1047 | 0.000 | 100.0 | 58.76 | 62.02 | 99.38 | 0.067 | 0.498 |
| reactive-native | 3 |  | 0.959 | 1042 | 1067 | 0.000 | 100.0 | 57.58 | 61.59 | 99.85 | 0.240 | 0.401 |

### cpu-control

| variant | repeats | ready ms | req/s | lat avg ms | lat p95 ms | fail % | checks % | rss avg MB | rss p95 MB | cpu avg % | cv req/s % | cv p95 % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| servlet-platform-jvm | 3 |  | 1.123 | 890.0 | 916.9 | 0.000 | 100.0 | 166.5 | 173.4 | 98.26 | 0.373 | 0.222 |
| servlet-virtual-jvm | 3 |  | 1.126 | 887.5 | 916.2 | 0.000 | 100.0 | 157.4 | 158.3 | 98.52 | 0.021 | 0.429 |
| reactive-jvm | 3 |  | 1.123 | 890.1 | 918.5 | 0.000 | 100.0 | 168.4 | 174.2 | 98.25 | 0.475 | 0.370 |
| servlet-platform-native | 3 |  | 0.964 | 1037 | 1060 | 0.000 | 100.0 | 61.89 | 63.29 | 97.55 | 0.052 | 0.128 |
| servlet-virtual-native | 3 |  | 0.980 | 1020 | 1045 | 0.000 | 100.0 | 60.51 | 62.01 | 98.53 | 0.045 | 0.298 |
| reactive-native | 3 |  | 0.961 | 1040 | 1063 | 0.000 | 100.0 | 59.53 | 61.48 | 97.93 | 0.101 | 0.316 |

### memory-bound

| variant | repeats | ready ms | req/s | lat avg ms | lat p95 ms | fail % | checks % | rss avg MB | rss p95 MB | cpu avg % | cv req/s % | cv p95 % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| servlet-platform-jvm | 3 |  | 59.81 | 166.2 | 277.9 | 0.000 | 100.0 | 288.3 | 318.1 | 97.90 | 2.065 | 1.561 |
| servlet-virtual-jvm | 3 |  | 93.00 | 107.0 | 177.0 | 0.006 | 99.99 | 225.7 | 233.0 | 99.55 | 7.138 | 16.26 |
| reactive-jvm | 3 |  | 54.67 | 181.8 | 311.2 | 0.000 | 100.0 | 315.6 | 333.4 | 99.48 | 1.487 | 1.972 |
| servlet-platform-native | 3 |  | 18.29 | 544.8 | 764.9 | 0.000 | 100.0 | 140.2 | 195.2 | 98.29 | 0.727 | 1.251 |
| servlet-virtual-native | 3 |  | 35.52 | 280.2 | 342.9 | 0.000 | 100.0 | 143.2 | 163.2 | 96.96 | 0.571 | 0.553 |
| reactive-native | 3 |  | 19.70 | 505.9 | 903.4 | 0.000 | 100.0 | 227.5 | 257.6 | 98.99 | 0.240 | 1.210 |

### mixed-baseline

| variant | repeats | ready ms | req/s | lat avg ms | lat p95 ms | fail % | checks % | rss avg MB | rss p95 MB | cpu avg % | cv req/s % | cv p95 % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| servlet-platform-jvm | 3 |  | 28.77 | 853.8 | 1507 | 0.000 | 100.0 | 217.8 | 224.8 | 101.3 | 2.878 | 6.983 |
| servlet-virtual-jvm | 3 |  | 33.33 | 743.1 | 1287 | 0.000 | 100.0 | 230.1 | 236.2 | 100.3 | 4.466 | 0.842 |
| reactive-jvm | 3 |  | 30.56 | 810.5 | 1211 | 0.000 | 100.0 | 230.9 | 235.9 | 95.89 | 1.503 | 0.322 |
| servlet-platform-native | 3 |  | 88.00 | 279.5 | 410.5 | 0.000 | 100.0 | 122.2 | 139.8 | 71.35 | 3.361 | 1.510 |
| servlet-virtual-native | 3 |  | 91.26 | 270.6 | 416.6 | 0.000 | 100.0 | 124.5 | 145.8 | 64.31 | 3.556 | 6.408 |
| reactive-native | 3 |  | 86.65 | 285.1 | 436.4 | 0.000 | 100.0 | 102.1 | 116.0 | 77.68 | 5.201 | 2.826 |

### mixed-stress

| variant | repeats | ready ms | req/s | lat avg ms | lat p95 ms | fail % | checks % | rss avg MB | rss p95 MB | cpu avg % | cv req/s % | cv p95 % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| servlet-platform-jvm | 3 |  | 43.94 | 1127 | 2848 | 0.000 | 100.0 | 250.0 | 257.8 | 99.55 | 2.010 | 5.330 |
| servlet-virtual-jvm | 3 |  | 51.04 | 974.1 | 1673 | 0.000 | 100.0 | 286.9 | 302.5 | 99.72 | 2.278 | 6.412 |
| reactive-jvm | 3 |  | 47.18 | 1054 | 1620 | 0.000 | 100.0 | 273.3 | 285.4 | 98.48 | 0.785 | 2.950 |
| servlet-platform-native | 3 |  | 79.49 | 620.9 | 848.1 | 0.000 | 100.0 | 152.1 | 173.8 | 66.47 | 1.019 | 1.753 |
| servlet-virtual-native | 3 |  | 107.3 | 463.2 | 667.4 | 0.000 | 100.0 | 165.9 | 192.7 | 73.20 | 0.840 | 0.851 |
| reactive-native | 3 |  | 91.29 | 544.5 | 707.5 | 0.000 | 100.0 | 114.8 | 143.3 | 85.32 | 1.450 | 3.644 |

### startup-control

| campaign | scenario | variant | repeats | VUS | duration | delay ms | records | DB pool | Tomcat workers | ready median ms | startup RSS median MB | req/s | lat p95 ms | fail % | rss avg MB | cpu avg % | cv req/s % | cv p95 % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-startup-control | scenario-01-startup | servlet-platform-jvm | 5 |  |  |  |  |  | 20 | 14212 | 163.3 |  |  |  |  |  |  |  |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-startup-control | scenario-01-startup | servlet-virtual-jvm | 5 |  |  |  |  |  | 20 | 14263 | 154.0 |  |  |  |  |  |  |  |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-startup-control | scenario-01-startup | reactive-jvm | 5 |  |  |  |  |  | 20 | 15261 | 158.1 |  |  |  |  |  |  |  |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-startup-control | scenario-01-startup | servlet-platform-native | 5 |  |  |  |  |  | 20 | 930.0 | 43.14 |  |  |  |  |  |  |  |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-startup-control | scenario-01-startup | servlet-virtual-native | 5 |  |  |  |  |  | 20 | 923.0 | 42.05 |  |  |  |  |  |  |  |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-startup-control | scenario-01-startup | reactive-native | 5 |  |  |  |  |  | 20 | 941.0 | 37.56 |  |  |  |  |  |  |  |

### db-thread-scaling

| campaign | scenario | variant | repeats | VUS | duration | delay ms | records | DB pool | Tomcat workers | ready median ms | startup RSS median MB | req/s | lat p95 ms | fail % | rss avg MB | cpu avg % | cv req/s % | cv p95 % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-05 | scenario-02-db-io | servlet-platform-jvm | 3 | 40 | 60s | 50 |  | 20 | 5 |  |  | 95.45 | 489.8 | 0.000 | 204.1 | 23.94 | 0.143 | 2.931 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-05 | scenario-02-db-io | servlet-virtual-jvm | 3 | 40 | 60s | 50 |  | 20 | 5 |  |  | 349.7 | 229.9 | 0.000 | 209.2 | 70.29 | 0.351 | 0.637 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-05 | scenario-02-db-io | reactive-jvm | 3 | 40 | 60s | 50 |  | 20 | 5 |  |  | 282.8 | 219.0 | 0.000 | 258.7 | 88.80 | 5.757 | 6.228 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-10 | scenario-02-db-io | servlet-platform-jvm | 3 | 40 | 60s | 50 |  | 20 | 10 |  |  | 190.7 | 254.3 | 0.000 | 207.6 | 35.14 | 0.286 | 1.435 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-10 | scenario-02-db-io | servlet-virtual-jvm | 3 | 40 | 60s | 50 |  | 20 | 10 |  |  | 351.4 | 233.8 | 0.000 | 227.4 | 68.36 | 2.380 | 2.105 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-10 | scenario-02-db-io | reactive-jvm | 3 | 40 | 60s | 50 |  | 20 | 10 |  |  | 294.5 | 204.8 | 0.000 | 247.3 | 85.29 | 5.619 | 9.925 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-20 | scenario-02-db-io | servlet-platform-jvm | 3 | 40 | 60s | 50 |  | 20 | 20 |  |  | 371.5 | 138.5 | 0.000 | 215.2 | 52.93 | 0.265 | 1.038 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-20 | scenario-02-db-io | servlet-virtual-jvm | 3 | 40 | 60s | 50 |  | 20 | 20 |  |  | 352.4 | 228.2 | 0.000 | 220.4 | 67.72 | 1.452 | 0.584 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-20 | scenario-02-db-io | reactive-jvm | 3 | 40 | 60s | 50 |  | 20 | 20 |  |  | 286.8 | 214.2 | 0.000 | 250.4 | 86.66 | 1.674 | 0.471 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-40 | scenario-02-db-io | servlet-platform-jvm | 3 | 40 | 60s | 50 |  | 20 | 40 |  |  | 369.2 | 189.5 | 0.000 | 217.9 | 62.59 | 0.311 | 0.720 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-40 | scenario-02-db-io | servlet-virtual-jvm | 3 | 40 | 60s | 50 |  | 20 | 40 |  |  | 346.2 | 230.5 | 0.000 | 211.9 | 71.24 | 0.731 | 0.412 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-40 | scenario-02-db-io | reactive-jvm | 3 | 40 | 60s | 50 |  | 20 | 40 |  |  | 305.3 | 204.5 | 0.000 | 256.9 | 80.05 | 1.858 | 8.705 |

### db-pool-scaling

| campaign | scenario | variant | repeats | VUS | duration | delay ms | records | DB pool | Tomcat workers | ready median ms | startup RSS median MB | req/s | lat p95 ms | fail % | rss avg MB | cpu avg % | cv req/s % | cv p95 % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-pool-scaling-pool-05 | scenario-02-db-io | servlet-platform-jvm | 3 | 40 | 60s | 50 |  | 5 | 40 |  |  | 96.50 | 974.7 | 0.000 | 208.5 | 26.53 | 0.132 | 1.831 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-pool-scaling-pool-05 | scenario-02-db-io | servlet-virtual-jvm | 3 | 40 | 60s | 50 |  | 5 | 40 |  |  | 95.30 | 918.9 | 0.000 | 203.5 | 29.04 | 0.141 | 2.443 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-pool-scaling-pool-05 | scenario-02-db-io | reactive-jvm | 3 | 40 | 60s | 50 |  | 5 | 40 |  |  | 90.02 | 621.1 | 0.000 | 219.7 | 37.70 | 0.267 | 1.035 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-pool-scaling-pool-10 | scenario-02-db-io | servlet-platform-jvm | 3 | 40 | 60s | 50 |  | 10 | 40 |  |  | 192.1 | 455.7 | 0.000 | 218.2 | 40.66 | 0.124 | 0.300 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-pool-scaling-pool-10 | scenario-02-db-io | servlet-virtual-jvm | 3 | 40 | 60s | 50 |  | 10 | 40 |  |  | 188.5 | 534.4 | 0.000 | 209.8 | 45.70 | 0.338 | 2.949 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-pool-scaling-pool-10 | scenario-02-db-io | reactive-jvm | 3 | 40 | 60s | 50 |  | 10 | 40 |  |  | 174.1 | 309.4 | 0.000 | 226.1 | 60.56 | 0.858 | 1.052 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-pool-scaling-pool-20 | scenario-02-db-io | servlet-platform-jvm | 3 | 40 | 60s | 50 |  | 20 | 40 |  |  | 372.2 | 188.4 | 0.000 | 219.2 | 60.95 | 0.649 | 0.422 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-pool-scaling-pool-20 | scenario-02-db-io | servlet-virtual-jvm | 3 | 40 | 60s | 50 |  | 20 | 40 |  |  | 347.9 | 229.8 | 0.000 | 214.2 | 70.07 | 0.433 | 1.966 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-db-pool-scaling-pool-20 | scenario-02-db-io | reactive-jvm | 3 | 40 | 60s | 50 |  | 20 | 40 |  |  | 296.1 | 202.2 | 0.000 | 258.6 | 83.47 | 2.191 | 2.078 |

### http-scaling

| campaign | scenario | variant | repeats | VUS | duration | delay ms | records | DB pool | Tomcat workers | ready median ms | startup RSS median MB | req/s | lat p95 ms | fail % | rss avg MB | cpu avg % | cv req/s % | cv p95 % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-http-scaling-vus-010 | scenario-03-http-fanout | servlet-platform-jvm | 3 | 10 | 60s | 75 |  | 10 | 20 |  |  | 31.37 | 349.3 | 0.000 | 227.3 | 48.42 | 0.153 | 0.676 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-http-scaling-vus-010 | scenario-03-http-fanout | servlet-virtual-jvm | 3 | 10 | 60s | 75 |  | 10 | 20 |  |  | 93.74 | 169.0 | 0.000 | 231.5 | 79.54 | 0.522 | 2.418 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-http-scaling-vus-010 | scenario-03-http-fanout | reactive-jvm | 3 | 10 | 60s | 75 |  | 10 | 20 |  |  | 102.5 | 135.1 | 0.000 | 256.3 | 86.09 | 1.110 | 6.100 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-http-scaling-vus-025 | scenario-03-http-fanout | servlet-platform-jvm | 3 | 25 | 60s | 75 |  | 10 | 20 |  |  | 31.38 | 933.8 | 0.000 | 232.7 | 47.67 | 0.300 | 0.356 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-http-scaling-vus-025 | scenario-03-http-fanout | servlet-virtual-jvm | 3 | 25 | 60s | 75 |  | 10 | 20 |  |  | 143.8 | 301.2 | 0.000 | 239.5 | 97.59 | 4.274 | 3.602 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-http-scaling-vus-025 | scenario-03-http-fanout | reactive-jvm | 3 | 25 | 60s | 75 |  | 10 | 20 |  |  | 150.8 | 289.1 | 0.000 | 265.7 | 101.7 | 1.332 | 2.701 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-http-scaling-vus-050 | scenario-03-http-fanout | servlet-platform-jvm | 3 | 50 | 60s | 75 |  | 10 | 20 |  |  | 31.43 | 2079 | 0.000 | 219.6 | 45.42 | 0.257 | 3.256 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-http-scaling-vus-050 | scenario-03-http-fanout | servlet-virtual-jvm | 3 | 50 | 60s | 75 |  | 10 | 20 |  |  | 161.0 | 519.7 | 0.000 | 265.6 | 100.6 | 4.753 | 7.230 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-http-scaling-vus-050 | scenario-03-http-fanout | reactive-jvm | 3 | 50 | 60s | 75 |  | 10 | 20 |  |  | 157.5 | 566.7 | 0.000 | 283.3 | 101.6 | 2.854 | 3.479 |

### memory-control

| campaign | scenario | variant | repeats | VUS | duration | delay ms | records | DB pool | Tomcat workers | ready median ms | startup RSS median MB | req/s | lat p95 ms | fail % | rss avg MB | cpu avg % | cv req/s % | cv p95 % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-01 | scenario-05-memory-bound | servlet-platform-jvm | 3 | 1 | 60s |  | 2000 |  | 20 |  |  | 84.63 | 17.85 | 0.000 | 217.8 | 92.77 | 0.950 | 0.214 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-01 | scenario-05-memory-bound | servlet-virtual-jvm | 3 | 1 | 60s |  | 2000 |  | 20 |  |  | 84.72 | 17.60 | 0.000 | 211.0 | 93.07 | 2.162 | 1.463 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-01 | scenario-05-memory-bound | reactive-jvm | 3 | 1 | 60s |  | 2000 |  | 20 |  |  | 76.54 | 20.11 | 0.000 | 222.0 | 93.49 | 3.783 | 2.836 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-02 | scenario-05-memory-bound | servlet-platform-jvm | 3 | 2 | 60s |  | 2000 |  | 20 |  |  | 67.96 | 61.91 | 0.000 | 228.6 | 99.91 | 0.443 | 0.333 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-02 | scenario-05-memory-bound | servlet-virtual-jvm | 3 | 2 | 60s |  | 2000 |  | 20 |  |  | 92.15 | 44.43 | 0.000 | 214.7 | 99.75 | 4.739 | 6.611 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-02 | scenario-05-memory-bound | reactive-jvm | 3 | 2 | 60s |  | 2000 |  | 20 |  |  | 61.41 | 69.41 | 0.000 | 235.3 | 101.1 | 1.303 | 1.993 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-05 | scenario-05-memory-bound | servlet-platform-jvm | 3 | 5 | 60s |  | 2000 |  | 20 |  |  | 71.77 | 109.1 | 0.000 | 261.5 | 97.71 | 8.466 | 6.822 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-05 | scenario-05-memory-bound | servlet-virtual-jvm | 3 | 5 | 60s |  | 2000 |  | 20 |  |  | 89.21 | 100.8 | 0.000 | 228.6 | 99.77 | 6.236 | 5.036 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-05 | scenario-05-memory-bound | reactive-jvm | 3 | 5 | 60s |  | 2000 |  | 20 |  |  | 57.01 | 176.6 | 0.000 | 287.7 | 98.77 | 1.750 | 1.400 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-10 | scenario-05-memory-bound | servlet-platform-jvm | 3 | 10 | 60s |  | 2000 |  | 20 |  |  | 60.33 | 272.0 | 0.000 | 291.7 | 98.93 | 1.519 | 1.432 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-10 | scenario-05-memory-bound | servlet-virtual-jvm | 3 | 10 | 60s |  | 2000 |  | 20 |  |  | 85.09 | 187.6 | 0.006 | 217.1 | 99.82 | 2.281 | 8.727 |
| 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-10 | scenario-05-memory-bound | reactive-jvm | 3 | 10 | 60s |  | 2000 |  | 20 |  |  | 54.32 | 321.2 | 0.000 | 310.5 | 99.37 | 2.780 | 4.383 |

### steady-state

| campaign | scenario | variant | repeats | VUS | duration | delay ms | records | DB pool | Tomcat workers | ready median ms | startup RSS median MB | req/s | lat p95 ms | fail % | rss avg MB | cpu avg % | cv req/s % | cv p95 % |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-cpu | scenario-04-cpu-bound | servlet-platform-jvm | 3 | 1 | 300s |  |  |  | 20 |  |  | 1.128 | 914.7 | 0.000 | 167.1 | 99.84 | 0.069 | 0.097 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-cpu | scenario-04-cpu-bound | servlet-virtual-jvm | 3 | 1 | 300s |  |  |  | 20 |  |  | 1.129 | 914.1 | 0.000 | 162.0 | 99.84 | 0.028 | 0.268 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-cpu | scenario-04-cpu-bound | reactive-jvm | 3 | 1 | 300s |  |  |  | 20 |  |  | 1.128 | 914.3 | 0.000 | 182.1 | 99.93 | 0.103 | 0.101 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-cpu | scenario-04-cpu-bound | servlet-platform-native | 3 | 1 | 300s |  |  |  | 20 |  |  | 0.962 | 1063 | 0.000 | 62.62 | 99.54 | 0.257 | 0.238 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-cpu | scenario-04-cpu-bound | servlet-virtual-native | 3 | 1 | 300s |  |  |  | 20 |  |  | 0.979 | 1046 | 0.000 | 61.76 | 99.83 | 0.117 | 0.181 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-cpu | scenario-04-cpu-bound | reactive-native | 3 | 1 | 300s |  |  |  | 20 |  |  | 0.960 | 1067 | 0.000 | 64.47 | 99.77 | 0.244 | 0.349 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-http | scenario-03-http-fanout | servlet-platform-jvm | 3 | 25 | 300s | 75 |  | 10 | 20 |  |  | 32.38 | 826.2 | 0.000 | 240.0 | 14.42 | 0.064 | 1.523 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-http | scenario-03-http-fanout | servlet-virtual-jvm | 3 | 25 | 300s | 75 |  | 10 | 20 |  |  | 247.3 | 124.3 | 0.000 | 261.7 | 57.67 | 0.388 | 0.493 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-http | scenario-03-http-fanout | reactive-jvm | 3 | 25 | 300s | 75 |  | 10 | 20 |  |  | 290.6 | 103.6 | 0.000 | 292.2 | 74.85 | 0.979 | 3.696 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-http | scenario-03-http-fanout | servlet-platform-native | 3 | 25 | 300s | 75 |  | 10 | 20 |  |  | 32.04 | 819.3 | 0.000 | 30.37 | 18.22 | 0.047 | 0.157 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-http | scenario-03-http-fanout | servlet-virtual-native | 3 | 25 | 300s | 75 |  | 10 | 20 |  |  | 214.2 | 150.0 | 0.000 | 105.9 | 72.19 | 0.245 | 0.292 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-http | scenario-03-http-fanout | reactive-native | 3 | 25 | 300s | 75 |  | 10 | 20 |  |  | 206.6 | 183.6 | 0.000 | 122.4 | 101.6 | 20.20 | 17.58 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-memory | scenario-05-memory-bound | servlet-platform-jvm | 3 | 5 | 300s |  | 2000 |  | 20 |  |  | 76.38 | 99.97 | 0.000 | 284.0 | 100.8 | 0.708 | 0.531 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-memory | scenario-05-memory-bound | servlet-virtual-jvm | 3 | 5 | 300s |  | 2000 |  | 20 |  |  | 104.5 | 66.87 | 0.009 | 244.6 | 100.0 | 3.829 | 9.541 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-memory | scenario-05-memory-bound | reactive-jvm | 3 | 5 | 300s |  | 2000 |  | 20 |  |  | 69.90 | 133.6 | 0.000 | 310.1 | 100.8 | 0.172 | 0.209 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-memory | scenario-05-memory-bound | servlet-platform-native | 3 | 5 | 300s |  | 2000 |  | 20 |  |  | 20.10 | 380.5 | 0.000 | 217.8 | 99.68 | 0.150 | 0.586 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-memory | scenario-05-memory-bound | servlet-virtual-native | 3 | 5 | 300s |  | 2000 |  | 20 |  |  | 34.55 | 192.4 | 0.000 | 141.2 | 100.1 | 0.319 | 0.719 |
| 2026-06-05-1141-v2.0.1-steady-state-steady-state-memory | scenario-05-memory-bound | reactive-native | 3 | 5 | 300s |  | 2000 |  | 20 |  |  | 20.55 | 474.7 | 0.000 | 236.7 | 99.76 | 0.046 | 2.214 |

## Ratios

| ratio | campaign | scenario | value | interpretation |
| --- | --- | --- | --- | --- |
| servlet-platform: JVM ready / Native ready | baseline | scenario-01-startup | 15.77 | Native startup speedup based on median ready time; higher is better. |
| servlet-platform: JVM RSS / Native RSS | baseline | scenario-01-startup | 3.770 | Native startup RSS reduction based on median RSS; higher is better. |
| servlet-virtual: JVM ready / Native ready | baseline | scenario-01-startup | 14.93 | Native startup speedup based on median ready time; higher is better. |
| servlet-virtual: JVM RSS / Native RSS | baseline | scenario-01-startup | 3.658 | Native startup RSS reduction based on median RSS; higher is better. |
| reactive: JVM ready / Native ready | baseline | scenario-01-startup | 16.20 | Native startup speedup based on median ready time; higher is better. |
| reactive: JVM RSS / Native RSS | baseline | scenario-01-startup | 4.293 | Native startup RSS reduction based on median RSS; higher is better. |
| virtual-jvm / platform-jvm throughput | db-thread-scarcity | scenario-02-db-io | 1.894 | Virtual thread throughput gain over platform threads. |
| reactive-jvm / platform-jvm throughput | db-thread-scarcity | scenario-02-db-io | 1.679 | Reactive throughput gain over platform servlet threads. |
| virtual-native / platform-native throughput | db-thread-scarcity | scenario-02-db-io | 1.930 | Virtual thread throughput gain over platform threads in native runtime. |
| reactive-native / platform-native throughput | db-thread-scarcity | scenario-02-db-io | 1.667 | Reactive throughput gain over platform servlet threads in native runtime. |
| virtual-jvm / platform-jvm throughput | stress | scenario-03-http-fanout | 7.271 | Virtual thread throughput gain over platform threads. |
| reactive-jvm / platform-jvm throughput | stress | scenario-03-http-fanout | 4.984 | Reactive throughput gain over platform servlet threads. |
| virtual-native / platform-native throughput | stress | scenario-03-http-fanout | 9.944 | Virtual thread throughput gain over platform threads in native runtime. |
| reactive-native / platform-native throughput | stress | scenario-03-http-fanout | 7.040 | Reactive throughput gain over platform servlet threads in native runtime. |
| servlet-platform: Native / JVM memory-bound throughput | baseline | scenario-05-memory-bound | 0.306 | Native throughput relative to JVM in memory-bound scenario. |
| servlet-virtual: Native / JVM memory-bound throughput | baseline | scenario-05-memory-bound | 0.382 | Native throughput relative to JVM in memory-bound scenario. |
| reactive: Native / JVM memory-bound throughput | baseline | scenario-05-memory-bound | 0.360 | Native throughput relative to JVM in memory-bound scenario. |
| cpu-control virtual-jvm / platform-jvm throughput | cpu-control | scenario-04-cpu-bound | 1.003 | CPU-bound control should stay close to 1.0. |
| cpu-control reactive-jvm / platform-jvm throughput | cpu-control | scenario-04-cpu-bound | 1.000 | CPU-bound control should stay close to 1.0. |

## Baseline Vs Stress

| scenario | variant | baseline req/s | stress req/s | stress / baseline req/s | baseline p95 ms | stress p95 ms | stress / baseline p95 | baseline rss MB | stress rss MB | stress - baseline rss MB |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| scenario-02-db-io | servlet-platform-jvm | 584.3 | 379.4 | 0.649 | 90.24 | 253.7 | 2.811 | 207.9 | 221.8 | 13.86 |
| scenario-02-db-io | servlet-virtual-jvm | 722.7 | 366.0 | 0.506 | 86.53 | 575.6 | 6.652 | 214.7 | 220.1 | 5.483 |
| scenario-02-db-io | reactive-jvm | 311.2 | 326.6 | 1.050 | 172.1 | 347.9 | 2.022 | 241.5 | 236.4 | -5.100 |
| scenario-02-db-io | servlet-platform-native | 696.6 | 376.1 | 0.540 | 73.98 | 233.2 | 3.152 | 54.73 | 62.57 | 7.840 |
| scenario-02-db-io | servlet-virtual-native | 688.4 | 365.9 | 0.532 | 68.16 | 509.3 | 7.471 | 50.73 | 59.84 | 9.112 |
| scenario-02-db-io | reactive-native | 422.8 | 310.0 | 0.733 | 96.90 | 305.3 | 3.151 | 85.47 | 114.4 | 28.92 |
| scenario-03-http-fanout | servlet-platform-jvm | 120.0 | 31.61 | 0.264 | 924.6 | 4560 | 4.932 | 232.0 | 234.2 | 2.152 |
| scenario-03-http-fanout | servlet-virtual-jvm | 147.1 | 229.9 | 1.563 | 648.9 | 837.7 | 1.291 | 258.0 | 329.0 | 71.01 |
| scenario-03-http-fanout | reactive-jvm | 131.9 | 157.6 | 1.194 | 776.6 | 1227 | 1.580 | 279.4 | 339.5 | 60.09 |
| scenario-03-http-fanout | servlet-platform-native | 261.7 | 32.08 | 0.123 | 323.7 | 3352 | 10.36 | 77.64 | 83.76 | 6.123 |
| scenario-03-http-fanout | servlet-virtual-native | 314.1 | 319.1 | 1.016 | 234.4 | 419.7 | 1.791 | 171.1 | 242.2 | 71.11 |
| scenario-03-http-fanout | reactive-native | 256.0 | 225.9 | 0.882 | 354.1 | 719.1 | 2.031 | 197.2 | 166.9 | -30.37 |
| scenario-06-mixed-workload | servlet-platform-jvm | 28.77 | 43.94 | 1.527 | 1507 | 2848 | 1.890 | 217.8 | 250.0 | 32.21 |
| scenario-06-mixed-workload | servlet-virtual-jvm | 33.33 | 51.04 | 1.532 | 1287 | 1673 | 1.300 | 230.1 | 286.9 | 56.84 |
| scenario-06-mixed-workload | reactive-jvm | 30.56 | 47.18 | 1.544 | 1211 | 1620 | 1.337 | 230.9 | 273.3 | 42.40 |
| scenario-06-mixed-workload | servlet-platform-native | 88.00 | 79.49 | 0.903 | 410.5 | 848.1 | 2.066 | 122.2 | 152.1 | 29.96 |
| scenario-06-mixed-workload | servlet-virtual-native | 91.26 | 107.3 | 1.175 | 416.6 | 667.4 | 1.602 | 124.5 | 165.9 | 41.39 |
| scenario-06-mixed-workload | reactive-native | 86.65 | 91.29 | 1.054 | 436.4 | 707.5 | 1.621 | 102.1 | 114.8 | 12.71 |

## JMH CPU Reference

| campaign_kind | scenario | benchmark | payload_size_kb | iterations | score_unit | repeats | campaign_ids | commits | score_avg | score_median | score_min | score_max | score_sd | score_cv_pct |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| jmh | scenario-04-cpu-jmh | thesisbench.jmh.HashComputationBenchmark.computeSha256 | 1024 | 10000 | us/op | 3 | 2026-06-05-1141-v2.0.1-jmh | 1f3dfafd2febfb4cbbc7e835f2f4a13302ec8ab9 | 26978454 | 26978846 | 26943739 | 27012775 | 34520 | 0.128 |
| jmh | scenario-04-cpu-jmh | thesisbench.jmh.HashComputationBenchmark.computeSha256 | 1024 | 50000 | us/op | 3 | 2026-06-05-1141-v2.0.1-jmh | 1f3dfafd2febfb4cbbc7e835f2f4a13302ec8ab9 | 134706464 | 134695958 | 134646282 | 134777152 | 66065 | 0.049 |
| jmh | scenario-04-cpu-jmh | thesisbench.jmh.HashComputationBenchmark.computeSha256 | 64.00 | 10000 | us/op | 3 | 2026-06-05-1141-v2.0.1-jmh | 1f3dfafd2febfb4cbbc7e835f2f4a13302ec8ab9 | 1693867 | 1693884 | 1690404 | 1697313 | 3454 | 0.204 |
| jmh | scenario-04-cpu-jmh | thesisbench.jmh.HashComputationBenchmark.computeSha256 | 64.00 | 50000 | us/op | 3 | 2026-06-05-1141-v2.0.1-jmh | 1f3dfafd2febfb4cbbc7e835f2f4a13302ec8ab9 | 8457031 | 8455203 | 8452464 | 8463428 | 5706 | 0.067 |

## Virtual Thread Pinning

| campaign_kind | scenario | variant | mode | delay_ms | concurrency | invocations | repeats | valid_repeats | campaign_ids | commits | successes_avg | successes_median | successes_min | successes_max | successes_sd | successes_cv_pct | failures_avg | failures_median | failures_min | failures_max | failures_sd | failures_cv_pct | latency_avg_ms_avg | latency_avg_ms_median | latency_avg_ms_min | latency_avg_ms_max | latency_avg_ms_sd | latency_avg_ms_cv_pct | latency_median_ms_avg | latency_median_ms_median | latency_median_ms_min | latency_median_ms_max | latency_median_ms_sd | latency_median_ms_cv_pct | latency_min_ms_avg | latency_min_ms_median | latency_min_ms_min | latency_min_ms_max | latency_min_ms_sd | latency_min_ms_cv_pct | latency_max_ms_avg | latency_max_ms_median | latency_max_ms_min | latency_max_ms_max | latency_max_ms_sd | latency_max_ms_cv_pct | virtual_thread_pinned_events_avg | virtual_thread_pinned_events_median | virtual_thread_pinned_events_min | virtual_thread_pinned_events_max | virtual_thread_pinned_events_sd | virtual_thread_pinned_events_cv_pct |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| pinning | scenario-07-virtual-thread-pinning | java21-pinning-probe-virtual-jvm | sync-bad | 100.0 | 5.000 | 30.00 | 3 | 3 | 2026-06-05-1141-v2.0.1-pinning-java21 | 0ac056d33bba3bfb0ee42821c11b7c623fb82b00 | 30.00 | 30.00 | 30.00 | 30.00 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 |  | 100.3 | 100.3 | 100.3 | 100.3 | 0.015 | 0.014 | 100.2 | 100.2 | 100.2 | 100.3 | 0.005 | 0.005 | 100.1 | 100.1 | 100.1 | 100.2 | 0.042 | 0.042 | 100.7 | 100.7 | 100.6 | 100.8 | 0.095 | 0.094 | 30.00 | 30.00 | 30.00 | 30.00 | 0.000 | 0.000 |
| pinning | scenario-07-virtual-thread-pinning | java21-pinning-probe-virtual-jvm | sync-good | 100.0 | 5.000 | 30.00 | 3 | 3 | 2026-06-05-1141-v2.0.1-pinning-java21 | 0ac056d33bba3bfb0ee42821c11b7c623fb82b00 | 30.00 | 30.00 | 30.00 | 30.00 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 |  | 100.7 | 100.7 | 100.5 | 100.8 | 0.151 | 0.150 | 100.5 | 100.4 | 100.4 | 100.6 | 0.099 | 0.098 | 100.1 | 100.2 | 100.1 | 100.2 | 0.033 | 0.033 | 102.1 | 102.2 | 101.8 | 102.3 | 0.255 | 0.250 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 |  |
| pinning | scenario-07-virtual-thread-pinning | servlet-virtual-jvm | native-pin | 100.0 | 5.000 | 30.00 | 3 | 3 | 2026-06-05-1141-v2.0.1-pinning | 1f3dfafd2febfb4cbbc7e835f2f4a13302ec8ab9 | 30.00 | 30.00 | 30.00 | 30.00 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 |  | 249.8 | 251.2 | 247.0 | 251.4 | 2.506 | 1.003 | 259.3 | 265.1 | 243.4 | 269.5 | 13.95 | 5.381 | 110.1 | 109.7 | 108.0 | 112.7 | 2.350 | 2.134 | 309.1 | 314.8 | 296.3 | 316.3 | 11.16 | 3.609 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 |  |
| pinning | scenario-07-virtual-thread-pinning | servlet-virtual-jvm | sync-bad | 100.0 | 5.000 | 30.00 | 3 | 3 | 2026-06-05-1141-v2.0.1-pinning | 1f3dfafd2febfb4cbbc7e835f2f4a13302ec8ab9 | 30.00 | 30.00 | 30.00 | 30.00 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 |  | 134.6 | 135.9 | 131.1 | 136.8 | 3.075 | 2.285 | 107.9 | 109.1 | 105.0 | 109.6 | 2.494 | 2.311 | 104.4 | 104.4 | 103.6 | 105.2 | 0.794 | 0.760 | 273.3 | 272.9 | 268.3 | 278.8 | 5.259 | 1.924 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 |  |
| pinning | scenario-07-virtual-thread-pinning | servlet-virtual-jvm | sync-good | 100.0 | 5.000 | 30.00 | 3 | 3 | 2026-06-05-1141-v2.0.1-pinning | 1f3dfafd2febfb4cbbc7e835f2f4a13302ec8ab9 | 30.00 | 30.00 | 30.00 | 30.00 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 |  | 132.1 | 131.9 | 130.8 | 133.6 | 1.372 | 1.038 | 106.8 | 106.7 | 105.3 | 108.4 | 1.544 | 1.445 | 103.7 | 103.5 | 103.4 | 104.1 | 0.361 | 0.348 | 267.6 | 266.3 | 265.9 | 270.6 | 2.584 | 0.966 | 0.000 | 0.000 | 0.000 | 0.000 | 0.000 |  |

## Campaign Configuration

| campaign_kind | campaign_id | scenario | variants | repeats_per_variant | vus | duration | iterations | mode | warmup | warmup_vus | warmup_iterations | delay_ms | pricing_delay_ms | inventory_delay_ms | shipping_delay_ms | timeout_ms | records | top_n | db_pool | platform_tomcat_threads | image_tags | commits |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| baseline | 2026-06-05-1141-v2.0.1-baseline | scenario-01-startup | 6 | 3 |  |  |  |  |  |  |  |  |  |  |  |  |  |  |  | 20 | v2.0.1 | 1f3dfafd2feb |
| baseline | 2026-06-05-1141-v2.0.1-baseline | scenario-02-db-io | 6 | 3 | 30 | 60s |  |  | 15s | 5 |  | 0 |  |  |  |  |  |  | 10 | 20 | v2.0.1 | 1f3dfafd2feb |
| baseline | 2026-06-05-1141-v2.0.1-baseline | scenario-03-http-fanout | 6 | 3 | 50 | 60s |  |  | 15s | 5 |  | 0 |  |  |  | 3000 |  |  | 10 | 20 | v2.0.1 | 1f3dfafd2feb |
| baseline | 2026-06-05-1141-v2.0.1-baseline | scenario-04-cpu-bound | 6 | 3 | 1 | 60s |  |  | 15s | 1 |  |  |  |  |  | 30000 |  |  |  | 20 | v2.0.1 | 1f3dfafd2feb |
| baseline | 2026-06-05-1141-v2.0.1-baseline | scenario-05-memory-bound | 6 | 3 | 10 | 60s |  |  | 15s | 2 |  |  |  |  |  |  | 2000 | 10 |  | 20 | v2.0.1 | 1f3dfafd2feb |
| baseline | 2026-06-05-1141-v2.0.1-baseline | scenario-06-mixed-workload | 6 | 3 | 25 |  | 500 | throughput |  | 10 | 100 |  | 0 | 0 | 0 | 3000 |  |  | 10 | 20 | v2.0.1 | 1f3dfafd2feb |
| cpu-control | 2026-06-05-1141-v2.0.1-cpu-control | scenario-04-cpu-bound | 6 | 3 | 1 | 90s |  |  | 20s | 1 |  |  |  |  |  | 30000 |  |  |  | 20 | v2.0.1 | 1f3dfafd2feb |
| db-pool-scaling | 2026-06-05-1141-v2.0.1-hypothesis-controls-db-pool-scaling-pool-05 | scenario-02-db-io | 3 | 3 | 40 | 60s |  |  | 15s | 5 |  | 50 |  |  |  |  |  |  | 5 | 40 | v2.0.1 | 1f3dfafd2feb |
| db-pool-scaling | 2026-06-05-1141-v2.0.1-hypothesis-controls-db-pool-scaling-pool-10 | scenario-02-db-io | 3 | 3 | 40 | 60s |  |  | 15s | 5 |  | 50 |  |  |  |  |  |  | 10 | 40 | v2.0.1 | 1f3dfafd2feb |
| db-pool-scaling | 2026-06-05-1141-v2.0.1-hypothesis-controls-db-pool-scaling-pool-20 | scenario-02-db-io | 3 | 3 | 40 | 60s |  |  | 15s | 5 |  | 50 |  |  |  |  |  |  | 20 | 40 | v2.0.1 | 1f3dfafd2feb |
| db-thread-scaling | 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-05 | scenario-02-db-io | 3 | 3 | 40 | 60s |  |  | 15s | 5 |  | 50 |  |  |  |  |  |  | 20 | 5 | v2.0.1 | 1f3dfafd2feb |
| db-thread-scaling | 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-10 | scenario-02-db-io | 3 | 3 | 40 | 60s |  |  | 15s | 5 |  | 50 |  |  |  |  |  |  | 20 | 10 | v2.0.1 | 1f3dfafd2feb |
| db-thread-scaling | 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-20 | scenario-02-db-io | 3 | 3 | 40 | 60s |  |  | 15s | 5 |  | 50 |  |  |  |  |  |  | 20 | 20 | v2.0.1 | 1f3dfafd2feb |
| db-thread-scaling | 2026-06-05-1141-v2.0.1-hypothesis-controls-db-thread-scaling-workers-40 | scenario-02-db-io | 3 | 3 | 40 | 60s |  |  | 15s | 5 |  | 50 |  |  |  |  |  |  | 20 | 40 | v2.0.1 | 1f3dfafd2feb |
| db-thread-scarcity | 2026-06-05-1141-v2.0.1-db-thread-scarcity | scenario-02-db-io | 6 | 3 | 50 | 90s |  |  | 20s | 10 |  | 50 |  |  |  |  |  |  | 20 | 10 | v2.0.1 | 1f3dfafd2feb |
| http-scaling | 2026-06-05-1141-v2.0.1-hypothesis-controls-http-scaling-vus-010 | scenario-03-http-fanout | 3 | 3 | 10 | 60s |  |  | 15s | 5 |  | 75 |  |  |  | 5000 |  |  | 10 | 20 | v2.0.1 | 1f3dfafd2feb |
| http-scaling | 2026-06-05-1141-v2.0.1-hypothesis-controls-http-scaling-vus-025 | scenario-03-http-fanout | 3 | 3 | 25 | 60s |  |  | 15s | 5 |  | 75 |  |  |  | 5000 |  |  | 10 | 20 | v2.0.1 | 1f3dfafd2feb |
| http-scaling | 2026-06-05-1141-v2.0.1-hypothesis-controls-http-scaling-vus-050 | scenario-03-http-fanout | 3 | 3 | 50 | 60s |  |  | 15s | 5 |  | 75 |  |  |  | 5000 |  |  | 10 | 20 | v2.0.1 | 1f3dfafd2feb |
| jmh | 2026-06-05-1141-v2.0.1-jmh | scenario-04-cpu-jmh | 1 | 3 |  |  |  | jmh |  |  |  |  |  |  |  |  |  |  |  |  |  | 1f3dfafd2feb |
| memory-control | 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-01 | scenario-05-memory-bound | 3 | 3 | 1 | 60s |  |  | 15s | 1 |  |  |  |  |  |  | 2000 | 10 |  | 20 | v2.0.1 | 1f3dfafd2feb |
| memory-control | 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-02 | scenario-05-memory-bound | 3 | 3 | 2 | 60s |  |  | 15s | 1 |  |  |  |  |  |  | 2000 | 10 |  | 20 | v2.0.1 | 1f3dfafd2feb |
| memory-control | 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-05 | scenario-05-memory-bound | 3 | 3 | 5 | 60s |  |  | 15s | 1 |  |  |  |  |  |  | 2000 | 10 |  | 20 | v2.0.1 | 1f3dfafd2feb |
| memory-control | 2026-06-05-1141-v2.0.1-hypothesis-controls-memory-control-vus-10 | scenario-05-memory-bound | 3 | 3 | 10 | 60s |  |  | 15s | 1 |  |  |  |  |  |  | 2000 | 10 |  | 20 | v2.0.1 | 1f3dfafd2feb |
| pinning | 2026-06-05-1141-v2.0.1-pinning | scenario-07-virtual-thread-pinning | 1 | 3 | 5 |  | 30 | pinning |  |  |  | 100 |  |  |  |  |  |  |  |  |  | 1f3dfafd2feb |
| pinning | 2026-06-05-1141-v2.0.1-pinning-java21 | scenario-07-virtual-thread-pinning | 1 | 3 | 5 |  | 30 | pinning-java21-probe |  |  |  | 100 |  |  |  |  |  |  |  |  |  | 0ac056d33bba |
| startup-control | 2026-06-05-1141-v2.0.1-hypothesis-controls-startup-control | scenario-01-startup | 6 | 5 |  |  |  |  |  |  |  |  |  |  |  |  |  |  |  | 20 | v2.0.1 | 1f3dfafd2feb |
| steady-state | 2026-06-05-1141-v2.0.1-steady-state-steady-state-cpu | scenario-04-cpu-bound | 6 | 3 | 1 | 300s |  |  | 120s | 1 |  |  |  |  |  | 30000 |  |  |  | 20 | v2.0.1 | 1f3dfafd2feb |
| steady-state | 2026-06-05-1141-v2.0.1-steady-state-steady-state-http | scenario-03-http-fanout | 6 | 3 | 25 | 300s |  |  | 120s | 5 |  | 75 |  |  |  | 5000 |  |  | 10 | 20 | v2.0.1 | 1f3dfafd2feb |
| steady-state | 2026-06-05-1141-v2.0.1-steady-state-steady-state-memory | scenario-05-memory-bound | 6 | 3 | 5 | 300s |  |  | 120s | 2 |  |  |  |  |  |  | 2000 | 10 |  | 20 | v2.0.1 | 1f3dfafd2feb |
| stress | 2026-06-05-1141-v2.0.1-stress | scenario-02-db-io | 6 | 3 | 80 | 90s |  |  | 20s | 10 |  | 50 |  |  |  |  |  |  | 20 | 20 | v2.0.1 | 1f3dfafd2feb |
| stress | 2026-06-05-1141-v2.0.1-stress | scenario-03-http-fanout | 6 | 3 | 100 | 90s |  |  | 20s | 10 |  | 75 |  |  |  | 5000 |  |  | 20 | 20 | v2.0.1 | 1f3dfafd2feb |
| stress | 2026-06-05-1141-v2.0.1-stress | scenario-06-mixed-workload | 6 | 3 | 50 |  | 2000 | throughput |  | 15 | 200 |  | 50 | 50 | 50 | 5000 |  |  | 20 | 20 | v2.0.1 | 1f3dfafd2feb |

## Quality Checks

| severity | campaign_kind | calibration | campaign_id | scenario | variant | repeat | check | details |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-06-mixed-workload | reactive-native | 1 | low-rss-samples | Only 3 measured RSS samples. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-06-mixed-workload | reactive-native | 2 | low-rss-samples | Only 3 measured RSS samples. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-06-mixed-workload | reactive-native | 3 | low-rss-samples | Only 3 measured RSS samples. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-06-mixed-workload | servlet-platform-native | 1 | low-rss-samples | Only 3 measured RSS samples. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-06-mixed-workload | servlet-platform-native | 2 | low-rss-samples | Only 3 measured RSS samples. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-06-mixed-workload | servlet-platform-native | 3 | low-rss-samples | Only 3 measured RSS samples. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-06-mixed-workload | servlet-virtual-native | 1 | low-rss-samples | Only 3 measured RSS samples. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-06-mixed-workload | servlet-virtual-native | 2 | low-rss-samples | Only 3 measured RSS samples. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-06-mixed-workload | servlet-virtual-native | 3 | low-rss-samples | Only 3 measured RSS samples. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-01-startup | servlet-platform-native |  | high-startup-ready-cv | Startup ready-time CV is 13.0%. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-01-startup | servlet-platform-native |  | high-startup-rss-cv | Startup RSS CV is 40.0%. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-01-startup | servlet-platform-native |  | startup-first-repeat-startup_rss_mb-gap | First-repeat startup RSS differs from the later-repeat median by 89.9%. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-01-startup | servlet-virtual-native |  | high-startup-ready-cv | Startup ready-time CV is 16.9%. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-01-startup | servlet-virtual-native |  | high-startup-rss-cv | Startup RSS CV is 52.1%. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-01-startup | servlet-virtual-native |  | startup-first-repeat-startup_rss_mb-gap | First-repeat startup RSS differs from the later-repeat median by 129.0%. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-01-startup | reactive-native |  | high-startup-ready-cv | Startup ready-time CV is 22.9%. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-01-startup | reactive-native |  | high-startup-rss-cv | Startup RSS CV is 61.1%. |
| warning | baseline | false | 2026-06-05-1141-v2.0.1-baseline | scenario-01-startup | reactive-native |  | startup-first-repeat-startup_rss_mb-gap | First-repeat startup RSS differs from the later-repeat median by 163.4%. |
| warning | steady-state | false | 2026-06-05-1141-v2.0.1-steady-state-steady-state-http | scenario-03-http-fanout | reactive-native |  | high-throughput-cv | Req/s CV is 20.2%. |
