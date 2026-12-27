# ЧСВ Чехарда 0.5.1

- `neoforge-1.21.1/` мод для NeoForge 1.21.1 (JDK 21), см. README внутри.
- `forge-1.12.2/` мод для Forge 1.12.2 (JDK 8, ForgeGradle 2.3), см. README внутри.
- `core/` общий код правил на Java 8 (математика QTE, траектории, цепочки, разбег, реплей, опыт) и самотест (766 проверок):
  `javac --release 8 -d out $(find core/src -name '*.java')` и `java -ea -cp out:test ru.csv.leapfrog.core.CoreSelfTest`.

Один jar на обе версии невозможен (разные загрузчики и Java), поэтому два jar. На сервере и у игроков должна стоять одна и та же версия.
