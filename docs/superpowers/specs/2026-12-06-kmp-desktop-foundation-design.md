# Design: Migração KMP do Mihon para Android + Desktop (JVM) — Sub-projeto 1: Fundação, Dados e Backup `.tachibk`

**Data:** 2026-12-06  
**Escopo:** Sub-projeto 1 de 3 (Fundação KMP, Camada de Dados, Fonte Local e Backup/Restore `.tachibk`)

---

## 1. Intenção e Motivação

O usuário quer ler seus mangás tanto no **celular (Android)** quanto no **PC (Windows/Desktop)** usando o ecossistema do Mihon — incluindo as **extensões online existentes (APKs)** — e conseguir **exportar e importar o arquivo de progresso do Mihon (`.tachibk`)** entre as duas plataformas para nunca perder o progresso de leitura, já que o Mihon não possui sistema de contas.

Uma restrição central do usuário é manter o aplicativo **leve e com o mínimo de gambiarras/bindings**, evitando emulação pesada no núcleo ou empacotamento de browsers inteiros (como Chromium/JCEF) sempre que possível.

Como a migração completa envolve subsistemas independentes e de complexidades muito diferentes, o trabalho é dividido em **3 sub-projetos sequenciais**:

1. **Sub-projeto 1 (este documento):** Fundação KMP (`android` + `jvm`), camada de dados (`:domain`, `:data`), arquivos/fonte local (`:core:archive`, `:source-local`) e extração do sistema de backup/progresso `.tachibk` para KMP.
2. **Sub-projeto 2 (futuro):** Módulo isolado `:extension-compat-jvm` para carregar APKs do Mihon na JVM (DEX → JVM + stubs mínimos de APIs Android) e integração leve com WebView nativo do SO (ex.: WebView2 no Windows) / importação de cookies para Cloudflare.
3. **Sub-projeto 3 (futuro):** Migração da UI para Compose Multiplatform (`:icons:*`, `:presentation-core`, `:core:navigation`, telas compartilhadas), reescrita do leitor (`ui/reader`) em Compose Multiplatform e criação do executável `:desktopApp`.

---

## 2. Objetivos, Não-Objetivos e Anti-Objetivos

### Objetivos (Sub-projeto 1)
- Habilitar o target `jvm` (Desktop) no convention plugin KMP do projeto (`PluginKotlinMultiplatform.kt`) e no `:i18n`, mantendo o build Android intacto.
- Migrar `:core:metro`, `:core:common`, `:source-api`, `:core-metadata`, `:domain`, `:data`, `:core:archive` e `:source-local` para KMP (`android` + `jvm`), preservando 100% da compatibilidade binária com extensões APK no `androidMain`.
- Extrair a lógica de criação, validação e restauração de arquivos `.tachibk` (protobuf) de `:app` para um módulo KMP compartilhado, operando sobre abstrações de I/O (`okio`) em vez de `Context`/`UniFile`.
- Provar via testes automatizados na JVM que um `.tachibk` gerado no formato oficial do Mihon pode ser restaurado no banco SQLite JVM (`BundledSQLiteDriver`), atualizado com progresso de leitura e re-exportado de forma compatível com o Android (incluindo preservação de `backupSourcePreferences` no ciclo Android → PC → Android).

### Não-Objetivos (fora do Sub-projeto 1)
- Carregar ou executar extensões APK no Desktop (pertence ao Sub-projeto 2).
- Bypass de Cloudflare ou WebView Desktop (pertence ao Sub-projeto 2).
- UI Desktop, Compose Multiplatform, navegação ou leitor de imagens (pertence ao Sub-projeto 3).
- Suporte a iOS/Native (migração de OkHttp/Jsoup/RxJava para Ktor/Ksoup) — fora de escopo.
- Sistema de contas ou sincronização automática em nuvem — o sync de progresso é explicitamente via arquivo `.tachibk`.
- Portar features exclusivas de Android: Widgets (`:presentation-widget`), Biometria (`ui/security`), Telemetria Firebase (`:telemetry`), Shizuku e Auto-updater de APK.

### Anti-Objetivos (o que tornaria o projeto um fracasso)
- **Contaminar o núcleo KMP com gambiarras Android:** `:domain`, `:data`, `:core:common` e o módulo de backup não podem conter stubs de `android.content.Context`, `SharedPreferences` ou `UniFile` em `commonMain`.
- **Quebrar compatibilidade com o Mihon Android oficial:** o schema SQLite (`tachiyomi.db`) e o formato protobuf do `.tachibk` devem permanecer 100% compatíveis com o app Android atual.
- **Tornar o app pesado:** não introduzir runtimes pesados (ex.: Chromium/JCEF ou segunda JVM) neste ou nos próximos sub-projetos.

---

## 3. Restrições Técnicas

- **Toolchain existente:** Kotlin `2.5.0`, AGP `9.5.3`, Java `17` (`mihonx.versions.java`), Android `minSdk = 26`, `compileSdk = 37.2`, `targetSdk = 36`.
- **Bibliotecas já presentes no catálogo (`gradle/libs.versions.toml`):**
  - DI: `dev.zacsweers.metro` (`1.6.1`).
  - Banco: `SQLDelight` (`2.4.1`) + `androidx.sqlite:sqlite-bundled` (`2.7.1`) + `sqldelight-androidx-driver` (`0.2.2`).
  - Serialização e I/O: `kotlinx.serialization` (`1.13.0`, JSON + Protobuf), `okio` (`3.18.2`), `kotlinx.datetime` (`0.8.0`), `kotlinx.coroutines` (`1.11.0`).
  - Recursos: `moko-resources` (`0.26.4`) em `:i18n`.
  - Paging: `androidx.paging` (`3.5.3`) — usar `paging-common` em `commonMain`.
- **Qualidade:** `./gradlew check` deve passar sem pular ou desabilitar verificações.
- **Alterações em `gradle/` necessárias (autorizadas mediante aprovação deste design):**
  - `gradle/build-logic/src/main/kotlin/PluginKotlinMultiplatform.kt`: adicionar target `jvm()` e source set intermediário `jvmCommonMain`.
  - `gradle/libs.versions.toml`: adicionar `androidx.paging:paging-common` (KMP) e trocar `xmlutil-core` de `core-android` para `core` (KMP).
- **Logging (`logcat`) *(decisão técnica proposta)*:** em vez de adicionar uma nova biblioteca de logging KMP em `libs.versions.toml`, encapsular o uso de `com.squareup.logcat:logcat` atrás de uma fachada `expect/actual` mínima em `:core:common` (`androidMain` continua chamando Square `logcat`; `jvmMain` escreve em `System.err`/logger padrão da JVM).

---

## 4. Abordagens Consideradas

Antes de definir este design, foram avaliadas três abordagens para combinar KMP Desktop, extensões online e leveza:

1. **Opção 1 — KMP 100% Limpo + Fontes JVM Puras (sem rodar APKs no PC):**
   - *Trade-off:* Limpeza e leveza máximas (zero stubs/DEX), mas não consegue executar os APKs prontos dos repositórios atuais do Mihon no PC sem recompilar cada fonte.
2. **Opção 2 — Núcleo KMP Limpo + Módulo Isolado de Compatibilidade APK sem Chromium (Escolhida):**
   - *Trade-off:* Mantém todo o núcleo compartilhado (`:domain`, `:data`, `:core:*`, backup, UI) 100% limpo e leve, isolando a tradução DEX→JVM e os stubs Android em um único módulo descartável no Sub-projeto 2 (`:extension-compat-jvm`) e usando WebView nativo do SO (WebView2 no Windows) em vez de empacotar Chromium.
   - *Motivo da escolha:* É a única abordagem que atende simultaneamente ao desejo de rodar as extensões online do Mihon no PC e à restrição de manter o app leve e sem contaminar o núcleo com gambiarras.
3. **Opção 3 — App KMP Leve conectado a um Servidor Local (ex.: Suwayomi):**
   - *Trade-off:* Zero código de compatibilidade APK no repositório, mas exige rodar uma segunda JVM (servidor auxiliar) no PC, aumentando consumo de RAM e quebrando a experiência de app standalone.

---

## 5. Arquitetura do Sub-projeto 1

### 5.1 Hierarquia de Source Sets
Nos módulos KMP que usam `mihonx.plugins.kotlin.multiplatform`:
- `commonMain`: código 100% agnóstico de plataforma (modelos, repositórios, casos de uso, queries SQLDelight, serialização `.tachibk`, interfaces de storage e preferências).
- `jvmCommonMain` (intermediário entre `commonMain` e `androidMain`/`jvmMain`, apenas onde necessário): código que depende de bibliotecas JVM puras presentes tanto no Android quanto no Desktop (ex.: `OkHttp`, `Jsoup`, `java.util.zip`).
- `androidMain`: implementações Android (SAF/`UniFile`, `SharedPreferences`, `Context`, `libarchive` Android, `ActivityManager`).
- `jvmMain`: implementações Desktop JVM (`okio.FileSystem` / `java.nio.file`, preferências em arquivo local, diretório de dados do usuário por SO, leitura de arquivos compactados na JVM).

### 5.2 Abstração de Storage (`PlatformFile` / `StorageFolderProvider`)
Hoje `StorageManager` (`:domain`), `:core:archive`, `:source-local` e `BackupCreator`/`BackupRestorer` dependem diretamente de `com.hippo.unifile.UniFile` e `android.content.Context`.
- **Decisão:** Introduzir uma abstração mínima de arquivo/diretório em `:core:common` (`commonMain`) cobrindo apenas as operações realmente usadas por `StorageManager`, `:core:archive`, `:source-local` e backup (listar filhos, criar diretório/arquivo, verificar existência, abrir `okio.Source` / `okio.Sink`, nome e identificador persistível).
- **`androidMain`:** encapsula `UniFile` + `Context` (preservando suporte completo a SAF no Android).
- **`jvmMain`:** encapsula `okio.Path` sobre `FileSystem.SYSTEM`.

### 5.3 Banco de Dados (`:data`)
Hoje `DatabaseBindings.kt` já usa `BundledSQLiteDriver` + `AndroidxSqliteDriver`.
- **Decisão:** Mover `Database.sq`, adapters e repositórios para `commonMain`.
- **`expect/actual` mínimo:** apenas para fornecer o `AndroidxSqliteDatabaseType` / caminho do arquivo `tachiyomi.db` (no Android via `FileProvider(context, "tachiyomi.db")`; no Desktop via caminho no diretório de dados da aplicação) e a flag `isLowRam` (`ActivityManager` no Android; `false` no Desktop).

### 5.4 Preferências (`:core:common`)
Hoje `PreferenceStore` já é uma interface limpa, mas sua única implementação persistente é `AndroidPreferenceStore` (`SharedPreferences`).
- **Decisão:** Manter `Preference` e `PreferenceStore` em `commonMain`.
- **`androidMain`:** mantém `AndroidPreferenceStore`.
- **`jvmMain`:** implementar `JvmPreferenceStore` persistindo em arquivo no diretório de configuração do app (leve, sem banco extra).

### 5.5 Módulo de Backup / Progresso `.tachibk`
Hoje o backup está dentro de `app/src/main/java/eu/kanade/tachiyomi/data/backup/`, acoplado a `Context`, `UniFile`, `WorkManager` (`BackupCreateWorker`, `BackupRestoreWorker`), notificações (`BackupNotifier`), `TrackerManager`, `DownloadCache` e `SharedPreferences` por fonte.
- **Decisão:** Extrair os modelos protobuf (`Backup`, `BackupManga`, `BackupChapter`, `BackupCategory`, `BackupHistory`, `BackupTracking`, `BackupSource`, `BackupPreference`, `BackupExtensionStore`), `BackupDecoder`, `BackupFileValidator`, `BackupCreator` e `BackupRestorer` (e seus sub-criadores/restauradores) para um módulo KMP compartilhado (`:core:backup` ou dentro de `:data`), operando sobre `okio.BufferedSource` / `okio.BufferedSink` e `PreferenceStore`.
- **Preservação de `backupSourcePreferences` no round-trip *(decisão técnica proposta)*:** para evitar que um ciclo Android → PC → Android perca as configurações das extensões do usuário, o módulo KMP inclui uma abstração leve `SourcePreferenceStore` indexada por `sourceKey` (`androidMain` usa `SharedPreferences` por fonte; `jvmMain` persiste os pares chave-valor em arquivo via `JvmPreferenceStore`), garantindo round-trip completo de `backupSourcePreferences`.
- **Hooks específicos de `:app` *(decisão técnica proposta)*:** dependências que ainda vivem em `:app` (`TrackerManager` para validação de trackers no `BackupFileValidator`, `DownloadCache` no `BackupRestorer`, e reagendamento de `LibraryUpdateWorker`/`BackupCreateWorker` no `PreferenceRestorer`) são injetadas via interfaces de hook — implementadas normalmente no `:app` (Android) e `no-op` na JVM até os Sub-projetos 2/3.
- **No `:app` (Android):** `BackupCreateWorker`, `BackupRestoreWorker` e `BackupNotifier` permanecem em `:app`, delegando a lógica real para o módulo KMP.
- **Compatibilidade:** A compressão GZIP + Protobuf (`kotlinx.serialization.protobuf`) e os números de campo (`@ProtoNumber`) não mudam, garantindo interoperabilidade total entre Android e PC.

### 5.6 `:source-api`, Fonte Local (`:source-local`) e Arquivos (`:core:archive`)
- **`:source-api` *(decisão técnica proposta — pré-requisito obrigatório de compilação)*:** como `:core-metadata`, `:domain`, `:data` e `:source-local` dependem diretamente de `projects.sourceApi`, `:source-api` precisa migrar para KMP (`android` + `jvm`) já no Sub-projeto 1:
  - `Page.uri`: usar `expect class PlatformUri` com `actual typealias PlatformUri = android.net.Uri` em `androidMain` (mantendo 100% de compatibilidade binária com APKs de extensões existentes) e um wrapper leve sobre `String` em `jvmMain`.
  - `ConfigurableSource` (que depende de `Context`, `SharedPreferences` e `androidx.preference.PreferenceScreen`): movida para `androidMain` no Sub-projeto 1, mantendo o contrato Android intacto até o Sub-projeto 2 introduzir a ponte no `:extension-compat-jvm`.
  - `RxJava`, `Jsoup` e `Injekt`: permanecem em `jvmCommonMain`, funcionando tanto no Android quanto na JVM sem alterar o contrato das fontes.
- **`:core:archive`:** expor `ArchiveReader` e `ZipWriter` em `commonMain`. `androidMain` mantém `me.zhanghai.android.libarchive` + `ParcelFileDescriptor`; `jvmMain` usa leitura/escrita JVM (suportando `.cbz`/`.zip` nativamente e outros formatos conforme biblioteca escolhida).
- **`:source-local`:** substituir `Context`/`UniFile` pela abstração de storage, permitindo testar leitura de biblioteca local diretamente na JVM.
- **`:core-metadata`:** já possui 0 imports Android; migrar para `commonMain` trocando `xmlutil:core-android` por `xmlutil:core` multiplataforma.

---

## 6. O que Fica a Critério do Implementador (Builder)

- Nomeação exata dos tipos internos da abstração de storage (`PlatformFile` vs `StorageFile`, etc.), desde que sigam as convenções do Mihon.
- Formato de persistência interna do `JvmPreferenceStore` (JSON via `kotlinx.serialization` ou `Properties` via `okio`) e diretório padrão por SO (`%APPDATA%/Mihon` no Windows, XDG no Linux, Application Support no macOS).
- Escolha da biblioteca JVM leve para leitura de arquivos `.rar`/`.7z` em `:core:archive` (sendo `.zip`/`.cbz` obrigatório via `java.util.zip` sem dependências pesadas).
- Estrutura exata dos testes unitários na JVM que validam o ciclo completo de banco SQLite + export/import `.tachibk` + leitura de `.cbz` no `:source-local`.
