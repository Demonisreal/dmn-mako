# 0001 Stack und Versionen

- Status: angenommen
- Datum: 2026-11-23

## Kontext und Problem

Der Stack steht in der Linie fest: Java 25, Spring Boot 4 mit Spring Modulith, Maven, PostgreSQL, Kafka, Keycloak und Angular. Das ist die Kombination, die in Java-Projekten bei Energieversorgern und Netzbetreibern häufig anzutreffen ist. Offen war, welche Versionen genau, und ob die neueste Boot-Version schon mit Spring Modulith zusammenpasst.

## Entscheidungstreiber

- Nur stabile Versionen, keine Snapshots, Milestones oder Release Candidates.
- Versionen werden gelesen, nicht erinnert. Quelle ist die `maven-metadata.xml` auf Maven Central bzw. die Tag-Liste der Container-Registry, Stand 2026-11-23.
- Was ein BOM verwaltet, wird nicht doppelt gepinnt. Eigene Pins neben dem Boot-BOM erzeugen Konflikte in der `dependencyConvergence`-Regel und widersprechen dem, was Spring getestet hat.

## Entscheidung

| Bereich | Version | Quelle oder Grund |
| --- | --- | --- |
| JDK | Temurin 25.0.5.1+2 (LTS) | Adoptium API, Prüfsumme geprüft |
| Maven | 3.10.2 über den Maven Wrapper 3.3.4 | Maven 4 liegt nur als 4.0.0-rc-7 vor |
| Spring Boot | 4.2.0 | `spring-boot-dependencies` |
| Spring Modulith | 2.2.0 | gebaut gegen Boot 4.2.0 und Spring Framework 7.1.0, also passend |
| springdoc-openapi | 3.2.1 | Parent ist Boot 4.2.0, kommt mit der ersten API |
| jqwik | 1.10.2 | kommt mit dem EDIFACT-Parser |
| PIT | 1.30.2 | kommt mit der AHB-Prüfung |
| JaCoCo | 0.8.16 | liest Java-25-Bytecode |
| Spotless | 3.12.0 mit google-java-format 2.0.0 | |
| maven-dependency-plugin | 3.11.0 | liefert den Pfad des Mockito-Agenten für die Tests |
| Enforcer, Surefire, Failsafe | 3.7.0, 3.6.1, 3.6.1 | |
| lz4-java (transitiv über kafka-clients) | 1.11.4 | Pin wegen CVE-2026-106451, siehe Nachtrag |
| snappy-java (transitiv über kafka-clients) | 1.1.10.12 | Pin wegen CVE-2026-108106 und CVE-2026-93451, siehe Nachtrag |

Vom Boot-BOM 4.2.0 übernommen und nicht überschrieben: Spring Framework 7.1.0, Testcontainers 2.0.5, Flyway 12.11.0, JUnit Jupiter 6.1.3, AssertJ 3.27.7, Mockito 5.24.0, Jackson 3.1.8, PostgreSQL-Treiber 42.7.14, Kafka-Client 4.4.0. ArchUnit 1.5.1 kommt über Spring Modulith. Testcontainers ab 2.0.2 ist nötig, weil Docker 29 nur noch API-Versionen ab 1.44 annimmt.

Container-Images:

| Dienst | Image |
| --- | --- |
| PostgreSQL | `postgres:18.7-alpine3.24` (auch in Testcontainers) |
| Kafka | `apache/kafka:4.4.0` im KRaft-Modus |
| Keycloak | `quay.io/keycloak/keycloak:26.8.2` |
| App und Simulator zur Laufzeit | `eclipse-temurin:25.0.5.1_2-jre-noble` |
| Build-Stufe | `eclipse-temurin:25.0.5.1_2-jdk-noble` |

Die Angular-Version wird mit dem Klärfall-Cockpit festgelegt und hier nachgetragen.

**Build-Details, die erklärungsbedürftig sind:**

- **Mockito als Java-Agent.** Ab JDK 21 warnt die JVM, wenn sich ein Agent zur Laufzeit selbst lädt, und spätere Versionen werden das verbieten. Mockito tut das, sobald es initialisiert wird, und Spring Boot Test initialisiert es auch dann, wenn noch kein Test einen Mock baut. Deshalb wird Mockito wie in seiner Doku empfohlen über `-javaagent` geladen. Den Pfad zum Jar liefert `dependency:properties`. `--enable-native-access=ALL-UNNAMED` erlaubt JNA, das Testcontainers für Docker braucht, den Zugriff auf native Bibliotheken ohne Warnung.
- **Nur Maven Central.** Die POMs von Flyway 12 tragen zwei weitere Repositories ein (`flyway-community-db-support` auf GitHub Packages und einen Feed von Redgate). Beide verlangen eine Anmeldung, und Maven 3.10 fragt sie bei jedem Build an. `.mvn/maven.config` schließt sie über den Remote Repository Filter aus. Diese Schlüssel kennt erst der Resolver von Maven 3.10, deshalb verlangt der Enforcer mindestens Maven 3.10. Alles, was dmn-mako braucht, liegt auf Maven Central. So kommt auch keine Abhängigkeit unbemerkt aus einer anderen Quelle.

Bewusst nicht dabei: Lombok (Records reichen, der Enforcer verbietet es), MapStruct, Camunda.

## Verworfene Alternative: Java 21 und Spring Boot 3.5

Java 21 mit Boot 3.5 ist das, was viele Kunden heute betreiben. Dagegen spricht: Die freie Wartung von Boot 3.5 endete im Juni 2026, und ein neues Projekt sollte nicht auf einer Linie ohne freie Patches beginnen.

Was bei einem Kunden auf Java 17 oder 21 anders wäre:

- **Java 17:** keine Virtual Threads, also ein klassischer Thread-Pool für blockierende Arbeit. Kein Pattern Matching über Records in `switch`, stattdessen `instanceof`-Ketten oder das Visitor-Muster für die Nachrichtentypen.
- **Java 21:** Virtual Threads und Record Patterns sind vorhanden. Es fehlen die späteren Verbesserungen bei Virtual Threads und `synchronized` (JEP 491). Ohne diese kann ein Virtual Thread in `synchronized`-Blöcken seinen Träger-Thread blockieren.
- **Boot 3 statt 4:** Paketnamen und Starter weichen ab, zum Beispiel ein eigener Flyway-Starter erst ab Boot 4. Dazu kommen Jackson 2 statt 3 und Spring Modulith 1.x mit einem anderen Schema der Event-Publication-Tabelle. Fachcode und Modulgrenzen blieben gleich, betroffen wären Konfiguration und Infrastruktur.

## Folgen

- Gut: aktueller Stand, und alle Versionen stehen zentral im Parent-POM.
- Schlecht: Die Linien Boot 4.2 und Modulith 2.2 sind jung. Antworten auf Stack Overflow und Beispiele im Netz beziehen sich oft noch auf Boot 3.
- Dependabot meldet neue Versionen. Jede Hebung einer Hauptlinie bekommt einen Nachtrag in diesem ADR.

## Nachtrag 2026-12-03: Pins für transitive Abhängigkeiten mit Sicherheitslücken

kafka-clients 4.4.0 bringt `at.yawk.lz4:lz4-java` 1.11.2 und `org.xerial.snappy:snappy-java` 1.1.10.7 mit. Für beide melden OSV und Trivy Schwachstellen (lz4-java: CVE-2026-106451, behoben in 1.11.4; snappy-java: CVE-2026-108106 und CVE-2026-93451, behoben in 1.1.10.9). Weder das Boot- noch das Modulith-BOM verwaltet die beiden. Deshalb stehen sie mit eigener Version im `dependencyManagement` des Parent-POM, die Regel gegen doppelte Pins bleibt unberührt.

Gewählt ist jeweils die neueste Version derselben Linie, die kafka-clients selbst verwendet (Maven Central, Stand 2026-12-03): lz4-java 1.11.4 statt 1.15.0, snappy-java 1.1.10.12. Ein Sprung auf eine neue Linie einer Kompressionsbibliothek unter Kafka wäre ungetestet. Bringt eine neue kafka-clients-Version selbst eine behobene Fassung mit, fallen die Pins wieder weg.
