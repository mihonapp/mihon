# Mihon KMP Desktop Foundation (Sub-projeto 1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Migrar a fundação compartilhada do Mihon (`:i18n`, `:core:metro`, `:core:common`, `:source-api`, `:core-metadata`, `:domain`, `:data`, `:core:archive`, `:source-local` e backup/restore `.tachibk`) para Kotlin Multiplatform (`android` + `jvm`), garantindo compatibilidade total com o app Android e interoperabilidade de progresso `.tachibk` na JVM.

**Architecture:** Habilitar o target `jvm` e o source set intermediário `jvmCommonMain` no convention plugin `PluginKotlinMultiplatform`, abstrair filesystem (`PlatformFile`), logging (`logcat`) e preferências (`JvmPreferenceStore`) em `:core:common`, preservar compatibilidade binária de `:source-api` no Android via `expect class PlatformUri` (`actual typealias` para `android.net.Uri`), migrar `:domain`/`:data`/`:core:archive`/`:source-local` para `commonMain` e extrair a lógica de `.tachibk` de `:app` para `:core:backup`.

**Tech Stack:** Kotlin 2.5.0, AGP 9.5.3, Java 17, Metro DI 1.6.1, SQLDelight 2.4.1 + `androidx.sqlite:sqlite-bundled` 2.7.1, `kotlinx.serialization` (JSON + Protobuf) 1.13.0, Okio 3.18.2, `androidx.paging:paging-common` 3.5.3, `moko-resources` 0.26.4, `xmlutil` 1.0.2.

**Spec:** [docs/superpowers/specs/2026-12-06-kmp-desktop-foundation-design.md](file:///c:/Users/User/Documents/ws-intellij/mihon_windows/docs/superpowers/specs/2026-12-06-kmp-desktop-foundation-design.md)

## Global Constraints

- Kotlin `2.5.0`, AGP `9.5.3`, Java `17` (`mihonx.versions.java`), Android `minSdk = 26`, `compileSdk = 37.2`, `targetSdk = 36`.
- Nenhum stub de `android.content.Context`, `SharedPreferences` ou `UniFile` pode entrar em `commonMain` de `:core:common`, `:domain`, `:data`, `:core:archive`, `:source-local` ou `:core:backup`.
- Compatibilidade 100% preservada com o schema SQLite (`tachiyomi.db`), formato protobuf `.tachibk` (`@ProtoNumber` + GZIP) e ABI binária de `Page(index, url, imageUrl, uri: android.net.Uri?)` no Android.
- Não adicionar biblioteca nova de logging KMP; encapsular `com.squareup.logcat:logcat` em fachada `expect/actual` em `:core:common`.
- `./gradlew check` deve passar ao final de cada tarefa (ou `./gradlew :<módulo>:check` durante o desenvolvimento + `./gradlew check` completo antes de fechar a fase); nunca pular ou desabilitar checks.
- Seguir as regras de commit de `AGENTS.md` (título imperativo ≤ 72 caracteres, um assunto por commit, cada commit compila isoladamente).

## Review Focus

- **Arquivo `.tachibk` corrompido ou não-gzipped:** `BackupDecoder` deve ler tanto stream GZIP quanto protobuf puro e lançar erro descritivo em arquivos inválidos sem corromper o banco (testado na Task 8).
- **Round-trip Android → PC → Android preservando `backupSourcePreferences`:** restaurar `.tachibk` na JVM, atualizar progresso de capítulo (`read` / `last_page_read`) e re-exportar deve manter o progresso novo e todas as preferências de fonte originais (testado na Task 8).
- **Diretório de storage removido externamente na JVM:** se `autobackup`, `downloads` ou `local` for apagado fora do app, `StorageManager` deve invalidar o cache via `PlatformFile.exists()` e recriá-lo sem lançar `NoSuchFileException` (testado na Task 5).
- **Caminhos Windows e nomes Unicode em `.cbz` locais:** `LocalSource` e `ArchiveReader` JVM devem listar e ler mangás/capítulos com espaços, acentos e separadores `\` corretamente no Windows (testado na Task 7).
- **Escrita concorrente em `JvmPreferenceStore` e SQLite WAL:** múltiplas atualizações simultâneas de preferências e queries SQLite não podem corromper o arquivo de preferências (escrita atômica via arquivo temporário) nem falhar com `SQLITE_BUSY` (`busy_timeout = 3000` + WAL) (testado nas Tasks 3 e 6).

---

### Task 1: Habilitar target `jvm` e `jvmCommonMain` no Build-Logic e validar `:i18n`

**Files:**
- Modify: `gradle/build-logic/src/main/kotlin/PluginKotlinMultiplatform.kt:18-54`
- Modify: `gradle/libs.versions.toml` (adicionar `androidx-paging-common` e trocar `xmlutil-core` para artefato multiplataforma `io.github.pdvrieze.xmlutil:core`)
- Modify: `i18n/build.gradle.kts:11-28`

**Interfaces:**
- Produces: convention plugin `mihonx.plugins.kotlin.multiplatform` com targets `android` + `jvm`, hierarquia `commonMain` → `jvmCommonMain` → (`androidMain`, `jvmMain`) e `commonTest` → `jvmCommonTest` → (`androidHostTest`, `jvmTest`).

- [ ] **Step 1: Atualizar `PluginKotlinMultiplatform.kt`**
  Adicionar `jvm()` no bloco `kotlin { ... }`, configurar `applyDefaultHierarchyTemplate` criando o grupo intermediário `jvmCommon` compartilhado entre `android` e `jvm`, e configurar `jvmToolchain(mihonx.versions.java.get().toInt())` / `JavaVersion.VERSION_17`.
- [ ] **Step 2: Atualizar `gradle/libs.versions.toml`**
  Adicionar `androidx-paging-common = { module = "androidx.paging:paging-common", version.ref = "androidx-paging" }` e alterar `xmlutil-core` para `io.github.pdvrieze.xmlutil:core`.
- [ ] **Step 3: Verificar compilação e testes de `:i18n` em Android e JVM**
  Run: `./gradlew :i18n:check`
  Expected: `BUILD SUCCESSFUL` com tarefas `:i18n:jvmTest` e `:i18n:testAndroidHostTest` (ou equivalentes) executando sem erro.
- [ ] **Step 4: Commit**
  Commitar alterações de build-logic, catálogo e `:i18n` com mensagem imperativa `Add JVM target to Kotlin Multiplatform convention plugin`.

---

### Task 2: Migrar `:core:metro` para KMP (`commonMain`)

**Files:**
- Modify: `core/metro/build.gradle.kts`
- Move: `core/metro/src/main/kotlin/mihon/core/metro/*.kt` → `core/metro/src/commonMain/kotlin/mihon/core/metro/*.kt`

**Interfaces:**
- Produces: `AppCoroutineScope`, `GraphProvider`, `IsDebugBuild` e utilitários de `:core:metro` disponíveis em `commonMain` para `android` e `jvm`.

- [ ] **Step 1: Converter `core/metro/build.gradle.kts` para `mihonx.plugins.kotlin.multiplatform`**
  Substituir `mihonx.plugins.android.library` por `mihonx.plugins.kotlin.multiplatform`, configurar `kotlin { android { namespace = "mihon.core.metro" } }` e declarar `implementation(libs.metro.runtime)` em `commonMain.dependencies`.
- [ ] **Step 2: Mover os 4 arquivos Kotlin para `commonMain`**
  Mover `AppCoroutineScope.kt`, `GraphProvider.kt`, `IsDebugBuild.kt` e `Utils.kt` de `src/main/kotlin` para `src/commonMain/kotlin`.
- [ ] **Step 3: Verificar `:core:metro` em Android e JVM**
  Run: `./gradlew :core:metro:check`
  Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 4: Commit**
  Commitar com mensagem `Migrate core:metro module to Kotlin Multiplatform`.

---

### Task 3: Migrar `:core:common` para KMP (`PlatformFile`, `logcat`, `JvmPreferenceStore`)

**Files:**
- Modify: `core/common/build.gradle.kts`
- Create: `core/common/src/commonMain/kotlin/tachiyomi/core/common/storage/PlatformFile.kt`
- Create: `core/common/src/androidMain/kotlin/tachiyomi/core/common/storage/AndroidPlatformFile.kt`
- Create: `core/common/src/jvmMain/kotlin/tachiyomi/core/common/storage/JvmPlatformFile.kt`
- Create: `core/common/src/commonMain/kotlin/tachiyomi/core/common/util/system/Logcat.kt`
- Create: `core/common/src/androidMain/kotlin/tachiyomi/core/common/util/system/Logcat.android.kt`
- Create: `core/common/src/jvmMain/kotlin/tachiyomi/core/common/util/system/Logcat.jvm.kt`
- Create: `core/common/src/jvmMain/kotlin/tachiyomi/core/common/preference/JvmPreferenceStore.kt`
- Create: `core/common/src/jvmMain/kotlin/tachiyomi/core/common/storage/JvmStorageFolderProvider.kt`
- Move: arquivos agnósticos de `core/common/src/main/kotlin` → `commonMain`, arquivos JVM puros (OkHttp/Network/Hash/TtlDiskCache) → `jvmCommonMain`, arquivos Android (`AndroidPreferenceStore`, `AndroidStorageFolderProvider`, `AndroidCookieJar`, `WebView*`, `JavaScriptEngine`, `ToastExtensions`, `DensityExtensions`, `DeviceUtil`, `UniFileExtensions`, `Localize`) → `androidMain`.
- Test: `core/common/src/jvmTest/kotlin/tachiyomi/core/common/preference/JvmPreferenceStoreTest.kt`
- Test: `core/common/src/jvmTest/kotlin/tachiyomi/core/common/storage/JvmPlatformFileTest.kt`

**Interfaces:**
- Produces:
  - `interface PlatformFile`: `val name: String?`, `val uriString: String`, `val isDirectory: Boolean`, `val isFile: Boolean`, `fun exists(): Boolean`, `fun listFiles(): List<PlatformFile>`, `fun findFile(name: String): PlatformFile?`, `fun createDirectory(name: String): PlatformFile?`, `fun createFile(name: String): PlatformFile?`, `fun delete(): Boolean`, `fun renameTo(name: String): Boolean`, `fun openSource(): okio.Source`, `fun openSink(): okio.Sink`, `fun lastModified(): Long`.
  - `expect fun platformFileFromUri(uri: String): PlatformFile?` (ou factory injetada `PlatformFileFactory` em `commonMain` para evitar `Context` global no Android).
  - `enum class LogPriority { VERBOSE, DEBUG, INFO, WARN, ERROR, ASSERT }` + `expect inline fun Any.logcat(priority: LogPriority = LogPriority.DEBUG, throwable: Throwable? = null, message: () -> String = { "" })`.
  - `class JvmPreferenceStore(private val file: okio.Path, private val fileSystem: okio.FileSystem = okio.FileSystem.SYSTEM) : PreferenceStore` com escrita atômica via arquivo temporário + rename.

- [ ] **Step 1: Escrever testes que falham para `JvmPreferenceStore` (incluindo escrita concorrente) e `JvmPlatformFile`**
  Em `JvmPreferenceStoreTest.kt`: testar persistência de `String`, `Long`, `Int`, `Float`, `Boolean`, `Set<String>`, `all()`, `delete()` e 20 coroutines gravando chaves distintas concorrentemente sem corromper o arquivo JSON/Properties ao recarregar. Em `JvmPlatformFileTest.kt`: testar `createDirectory`, `createFile`, `openSink`/`openSource`, `listFiles`, `delete` e `exists` após remoção externa.
- [ ] **Step 2: Converter `core/common/build.gradle.kts` para KMP e mover os arquivos para `commonMain` / `jvmCommonMain` / `androidMain`**
  Configurar `mihonx.plugins.kotlin.multiplatform`, separar dependências Android (`unifile`, `logcat`, `quickJs`, `androidx.core`, `androidx.webkit`) em `androidMain.dependencies` e manter `okio`, `kotlinx.coroutines`, `kotlinx.serialization`, `kotlinx.datetime` em `commonMain.dependencies` e `okhttp`/`apollo` em `jvmCommonMain.dependencies`.
- [ ] **Step 3: Implementar `PlatformFile`, `PlatformFileFactory`, fachada `logcat`, `JvmPreferenceStore` e `JvmStorageFolderProvider`**
  Garantir que `JvmPreferenceStore` use lock (`Mutex` / `ReentrantReadWriteLock`) e gravação atômica (escrever em `.tmp` e mover sobre o destino).
- [ ] **Step 4: Rodar testes de `:core:common` (JVM e Android)**
  Run: `./gradlew :core:common:check`
  Expected: `BUILD SUCCESSFUL` com `JvmPreferenceStoreTest` e `JvmPlatformFileTest` passando.
- [ ] **Step 5: Commit**
  Commitar com mensagem `Migrate core:common to KMP with PlatformFile, logcat facade, and JvmPreferenceStore`.

---

### Task 4: Migrar `:source-api` e `:core-metadata` para KMP

**Files:**
- Modify: `source-api/build.gradle.kts`
- Create: `source-api/src/commonMain/kotlin/eu/kanade/tachiyomi/source/model/PlatformUri.kt`
- Create: `source-api/src/androidMain/kotlin/eu/kanade/tachiyomi/source/model/PlatformUri.android.kt`
- Create: `source-api/src/jvmMain/kotlin/eu/kanade/tachiyomi/source/model/PlatformUri.jvm.kt`
- Move: `source-api/src/main/kotlin/eu/kanade/tachiyomi/source/ConfigurableSource.kt` → `source-api/src/androidMain/kotlin/eu/kanade/tachiyomi/source/ConfigurableSource.kt`
- Move: demais arquivos de `source-api/src/main/kotlin` → `jvmCommonMain` (os que usam `RxJava`/`Jsoup`/`OkHttp`) ou `commonMain` (`SManga`, `SChapter`, `MangasPage`, `Filter`, `FilterList`, `UpdateStrategy`, `Page`, `Source`, `CatalogueSource`, `SourceFactory`, `UnmeteredSource`).
- Modify: `core-metadata/build.gradle.kts`
- Move: `core-metadata/src/main/java/tachiyomi/core/metadata/**` → `core-metadata/src/commonMain/kotlin/tachiyomi/core/metadata/**`
- Test: `core-metadata/src/jvmTest/kotlin/tachiyomi/core/metadata/ComicInfoSerializationTest.kt`

**Interfaces:**
- Consumes: `:core:common` (`ProgressListener`, `NetworkHelper` em `jvmCommonMain`).
- Produces:
  - `expect class PlatformUri` (`actual typealias PlatformUri = android.net.Uri` em `androidMain`; `actual class PlatformUri(val value: String)` em `jvmMain`).
  - `open class Page(val index: Int, val url: String = "", var imageUrl: String? = null, @Transient var uri: PlatformUri? = null)` (ABI idêntica no Android!).
  - `ComicInfo` e `MangaDetails` serializáveis em `commonMain`.

- [ ] **Step 1: Escrever teste unitário JVM para `ComicInfo` e `MangaDetails` em `:core-metadata`**
  Testar deserialização de XML `ComicInfo.xml` real e conversão para `SManga` via `MangaDetails`.
- [ ] **Step 2: Migrar `:source-api` para KMP preservando ABI Android**
  Trocar `Page.uri: Uri?` para `PlatformUri?` (`actual typealias` para `android.net.Uri` no Android), mover `ConfigurableSource.kt` para `androidMain` e mover os arquivos `HttpSource`/`ParsedHttpSource`/`JsoupExtensions` para `jvmCommonMain`. Remover dependência `androidx.preference` de `commonMain` (deixar apenas em `androidMain`).
- [ ] **Step 3: Migrar `:core-metadata` para KMP (`commonMain`)**
  Trocar `android.library` por `mihonx.plugins.kotlin.multiplatform` e usar `xmlutil-core` + `xmlutil-serialization` em `commonMain`.
- [ ] **Step 4: Verificar compilação e testes de `:source-api` e `:core-metadata`**
  Run: `./gradlew :source-api:check :core-metadata:check`
  Expected: `BUILD SUCCESSFUL` com `ComicInfoSerializationTest` passando na JVM.
- [ ] **Step 5: Commit**
  Commitar com mensagem `Migrate source-api and core-metadata to Kotlin Multiplatform`.

---

### Task 5: Migrar `:domain` para KMP

**Files:**
- Modify: `domain/build.gradle.kts`
- Modify: `domain/src/commonMain/kotlin/tachiyomi/domain/manga/model/Manga.kt` (remover `@SuppressLint`)
- Modify: `domain/src/commonMain/kotlin/tachiyomi/domain/storage/service/StorageManager.kt` (trocar `Context`/`UniFile` por `PlatformFileFactory` / `PlatformFile` e manter extension/compatibilidade `UniFile` em `androidMain` para callers de `:app`)
- Move: `domain/src/main/java/**` → `domain/src/commonMain/kotlin/**` e testes de `domain/src/test` → `domain/src/jvmTest` (ou `commonTest` onde possível)
- Test: `domain/src/jvmTest/kotlin/tachiyomi/domain/storage/service/StorageManagerJvmTest.kt`

**Interfaces:**
- Consumes: `:core:common` (`PlatformFile`, `PlatformFileFactory`, `PreferenceStore`), `:core:metro`, `:source-api`.
- Produces: `StorageManager` em `commonMain` expondo `getAutomaticBackupsDirectory(): PlatformFile?`, `getDownloadsDirectory(): PlatformFile?`, `getLocalSourceDirectory(): PlatformFile?` (com sobrecargas/extensions `UniFile` em `androidMain` se necessário durante a transição de `:app`).

- [ ] **Step 1: Escrever teste JVM que falha para `StorageManager`**
  Em `StorageManagerJvmTest.kt`: testar criação automática de `autobackup`, `downloads` e `local`, cache de diretórios e o cenário de **Review Focus**: deletar o diretório `local` externamente no filesystem e confirmar que `getLocalSourceDirectory()` detecta `!exists()`, invalida o cache e recria o diretório sem lançar exceção.
- [ ] **Step 2: Converter `domain/build.gradle.kts` para KMP e atualizar dependências**
  Substituir `mihonx.plugins.android.library` por `mihonx.plugins.kotlin.multiplatform`, trocar `api(libs.androidx.paging.runtime)` por `api(libs.androidx.paging.common)` em `commonMain`, e manter `unifile` apenas em `androidMain` (para adapters de compatibilidade com `:app`).
- [ ] **Step 3: Refatorar `StorageManager.kt` e `Manga.kt` e mover fontes para `commonMain`**
  Usar `PlatformFileFactory` + `PlatformFile` em `StorageManager.kt` e remover os 6 imports Android do módulo.
- [ ] **Step 4: Rodar testes de `:domain` (existentes + `StorageManagerJvmTest`)**
  Run: `./gradlew :domain:check`
  Expected: `BUILD SUCCESSFUL` com todos os testes unitários passando na JVM e Android.
- [ ] **Step 5: Commit**
  Commitar com mensagem `Migrate domain module to Kotlin Multiplatform`.

---

### Task 6: Migrar `:data` para KMP (SQLDelight + `BundledSQLiteDriver` JVM)

**Files:**
- Modify: `data/build.gradle.kts`
- Modify: `data/src/commonMain/kotlin/tachiyomi/data/DatabaseBindings.kt`
- Create: `data/src/androidMain/kotlin/tachiyomi/data/DatabaseDriverConfig.android.kt`
- Create: `data/src/jvmMain/kotlin/tachiyomi/data/DatabaseDriverConfig.jvm.kt`
- Modify: `data/src/commonMain/kotlin/tachiyomi/data/release/ReleaseServiceImpl.kt` (extrair `android.os.Build` para `expect fun platformReleaseInfo()`)
- Modify: `data/src/commonMain/kotlin/tachiyomi/data/extension/store/NetworkExtensionStore.kt`, `NetworkLegacyExtension.kt`, `NetworkLegacyExtensionRepo.kt` (remover `@SuppressLint`)
- Move: `data/src/main/sqldelight/**` → `data/src/commonMain/sqldelight/**` e `data/src/main/java/**` → `data/src/commonMain/kotlin/**`
- Test: `data/src/jvmTest/kotlin/tachiyomi/data/DatabaseJvmTest.kt`

**Interfaces:**
- Consumes: `:domain`, `:core:common`, `:core:metro`, `:source-api`.
- Produces: `Database`, `SqlDriver` configurado com `BundledSQLiteDriver`, `PRAGMA busy_timeout = 3000`, `isForeignKeyConstraintsEnabled = true`, WAL habilitado, e todos os `*RepositoryImpl` em `commonMain`.

- [ ] **Step 1: Escrever teste JVM que falha para `Database` com `BundledSQLiteDriver`**
  Em `DatabaseJvmTest.kt`: abrir banco SQLite em diretório temporário JVM, inserir mangá + categoria + capítulos + histórico, consultar de volta e executar leituras/escritas concorrentes em múltiplas coroutines validando WAL + `busy_timeout = 3000` sem `SQLITE_BUSY`.
- [ ] **Step 2: Converter `data/build.gradle.kts` para KMP e configurar SQLDelight em `commonMain`**
  Usar `mihonx.plugins.kotlin.multiplatform`, configurar `sqldelight { databases { create("Database") { ... } } }`, e manter `sqldelight-androidxDriver` + `androidx-sqlite-bundled` + `androidx-paging-common` em `commonMain`.
- [ ] **Step 3: Extrair `DatabaseDriverConfig` (`expect/actual`) e `platformReleaseInfo`**
  `androidMain` fornece `AndroidxSqliteDatabaseType.FileProvider(context, "tachiyomi.db")` e `isLowRam` via `ActivityManager`; `jvmMain` fornece caminho de arquivo `tachiyomi.db` no diretório de dados do app e `isLowRam = false`.
- [ ] **Step 4: Rodar testes de `:data`**
  Run: `./gradlew :data:check`
  Expected: `BUILD SUCCESSFUL` com `DatabaseJvmTest` passando na JVM.
- [ ] **Step 5: Commit**
  Commitar com mensagem `Migrate data module and SQLDelight database to KMP`.

---

### Task 7: Migrar `:core:archive` e `:source-local` para KMP

**Files:**
- Modify: `core/archive/build.gradle.kts`
- Modify: `core/archive/src/commonMain/kotlin/mihon/core/archive/ArchiveReader.kt`, `ZipWriter.kt`, `EpubReader.kt`, `ArchiveEntry.kt`
- Create: `core/archive/src/androidMain/kotlin/mihon/core/archive/AndroidArchiveReader.kt`, `AndroidZipWriter.kt`
- Create: `core/archive/src/jvmMain/kotlin/mihon/core/archive/JvmArchiveReader.kt`, `JvmZipWriter.kt`
- Modify: `source-local/build.gradle.kts`
- Modify: `source-local/src/commonMain/kotlin/tachiyomi/source/local/**` (`LocalSource`, `LocalCoverManager`, `OrderBy`, `LocalSourceFileSystem`, `Archive`, `Format`, `EpubReaderExtensions`)
- Test: `source-local/src/jvmTest/kotlin/tachiyomi/source/local/LocalSourceJvmTest.kt`

**Interfaces:**
- Consumes: `:core:common` (`PlatformFile`), `:core-metadata`, `:domain` (`StorageManager`), `:source-api`, `:i18n`.
- Produces: `ArchiveReader` e `ZipWriter` operando sobre `PlatformFile` em `commonMain` (com `.zip`/`.cbz` nativo via `java.util.zip` em `jvmMain` e `libarchive` em `androidMain`), e `LocalSource` funcional na JVM.

- [ ] **Step 1: Escrever teste JVM que falha para `LocalSource` e `ArchiveReader` com `.cbz` Unicode no Windows**
  Em `LocalSourceJvmTest.kt`: criar uma pasta de mangá com espaços e caracteres Unicode (ex.: `Mangá Teste (ação)`), gerar um capítulo `Cap 01 - Início.cbz` via `ZipWriter` contendo `ComicInfo.xml` e páginas `001.jpg`/`002.jpg`, e validar que `LocalSource` lista o mangá, lê metadados do `ComicInfo.xml`, lista o capítulo e extrai as páginas na ordem correta.
- [ ] **Step 2: Migrar `:core:archive` para KMP**
  Definir `ArchiveReader`/`ZipWriter` em `commonMain` sobre `PlatformFile`; manter implementação `libarchive` + `UniFileExtensions` em `androidMain` e implementar `JvmArchiveReader`/`JvmZipWriter` com `java.util.zip` (e suporte opcional leve para `.rar`/`.7z` se necessário).
- [ ] **Step 3: Migrar `:source-local` para KMP**
  Substituir `UniFile` e `Context` por `PlatformFile` e `StorageManager`, movendo `LocalSource` e helpers para `commonMain`.
- [ ] **Step 4: Rodar testes de `:core:archive` e `:source-local`**
  Run: `./gradlew :core:archive:check :source-local:check`
  Expected: `BUILD SUCCESSFUL` com `LocalSourceJvmTest` passando na JVM.
- [ ] **Step 5: Commit**
  Commitar com mensagem `Migrate core:archive and source-local to KMP`.

---

### Task 8: Extrair Backup/Restore `.tachibk` para `:core:backup` (KMP) e validar round-trip

**Files:**
- Modify: `settings.gradle.kts` (adicionar `include(":core:backup")`)
- Create: `core/backup/build.gradle.kts`
- Move/Refactor: `app/src/main/java/eu/kanade/tachiyomi/data/backup/models/**` → `core/backup/src/commonMain/kotlin/eu/kanade/tachiyomi/data/backup/models/**`
- Move/Refactor: `BackupDecoder.kt`, `BackupStream.kt`, `BackupFileValidator.kt`, `create/BackupCreator.kt`, `create/BackupOptions.kt`, `create/creators/**`, `restore/BackupRestorer.kt`, `restore/RestoreOptions.kt`, `restore/restorers/**` → `core/backup/src/commonMain/kotlin/...`
- Create: `core/backup/src/commonMain/kotlin/eu/kanade/tachiyomi/data/backup/SourcePreferenceStore.kt`
- Create: `core/backup/src/androidMain/kotlin/eu/kanade/tachiyomi/data/backup/AndroidSourcePreferenceStore.kt`
- Create: `core/backup/src/jvmMain/kotlin/eu/kanade/tachiyomi/data/backup/JvmSourcePreferenceStore.kt`
- Create: `core/backup/src/commonMain/kotlin/eu/kanade/tachiyomi/data/backup/BackupPlatformHooks.kt` (interfaces para validação de trackers, invalidação de `DownloadCache`, reagendamento de workers e callback de progresso/notificação)
- Modify: `app/build.gradle.kts` (adicionar `implementation(projects.core.backup)`)
- Modify: `app/src/main/java/eu/kanade/tachiyomi/data/backup/create/BackupCreateWorker.kt`, `restore/BackupRestoreWorker.kt`, `BackupNotifier.kt` (delegar para `:core:backup` fornecendo implementações Android dos hooks)
- Test: `core/backup/src/jvmTest/kotlin/eu/kanade/tachiyomi/data/backup/BackupRoundTripJvmTest.kt`

**Interfaces:**
- Consumes: `:data` (`Database`, repositórios), `:domain`, `:core:common` (`PlatformFile`, `PreferenceStore`), `:core:metro`, `:i18n`.
- Produces:
  - `BackupDecoder.decodeMetadata(source: () -> okio.BufferedSource)` e `decodeEntries(source: () -> okio.BufferedSource): Flow<BackupManga>`.
  - `BackupCreator.backup(target: PlatformFile, options: BackupOptions): String` (ou `okio.BufferedSink`).
  - `BackupRestorer.restore(source: PlatformFile, options: RestoreOptions, listener: BackupProgressListener)`.
  - `interface SourcePreferenceStore`: `fun listSourceKeys(): List<String>`, `fun getPreferences(sourceKey: String): Map<String, Any?>`, `fun putPreferences(sourceKey: String, values: Map<String, Any?>)`.

- [ ] **Step 1: Escrever testes JVM que falham para `BackupDecoder` e round-trip `.tachibk`**
  Em `BackupRoundTripJvmTest.kt`:
  1. Testar `BackupDecoder` com stream GZIP válido, stream protobuf puro (não-gzipped) válido e stream corrompido (deve lançar exceção descritiva sem deixar estado parcial).
  2. Testar o ciclo completo Android → PC → Android: codificar um `Backup` completo (com mangás, capítulos lidos, `lastPageRead`, histórico, categorias, trackers e `backupSourcePreferences`), restaurar em um banco SQLite JVM + `JvmSourcePreferenceStore`, atualizar o progresso de leitura de um capítulo no banco JVM, exportar novo `.tachibk` com `BackupCreator`, decodificar o arquivo exportado e verificar que o novo progresso E todos os `backupSourcePreferences` originais foram preservados intactos.
- [ ] **Step 2: Criar módulo `:core:backup` e mover modelos + `BackupDecoder`/`BackupStream`**
  Manter os pacotes `eu.kanade.tachiyomi.data.backup.*` e todos os `@ProtoNumber` inalterados para compatibilidade binária e de imports.
- [ ] **Step 3: Extrair `BackupCreator`, `BackupRestorer`, `BackupFileValidator`, `SourcePreferenceStore` e `BackupPlatformHooks`**
  Remover acoplamento com `Context`, `Uri`, `UniFile`, `BackupNotifier`, `TrackerManager`, `DownloadCache` e workers de `:app`, injetando hooks limpos.
- [ ] **Step 4: Reconectar `:app` ao `:core:backup` e rodar verificação completa do projeto**
  Run: `./gradlew :core:backup:check` e em seguida `./gradlew check` (verificação completa de todos os módulos Android + JVM).
  Expected: `BUILD SUCCESSFUL` com `BackupRoundTripJvmTest` e todos os checks existentes do Mihon passando.
- [ ] **Step 5: Commit**
  Commitar com mensagem `Extract .tachibk backup and restore logic to KMP core:backup module`.
