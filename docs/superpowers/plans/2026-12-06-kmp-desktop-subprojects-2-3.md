# Mihon KMP Desktop — Sub-projetos 2 e 3 Implementation Plan

> **For agentic workers:** Execute task-by-task via subagent-driven development. Each task ends with passing Gradle checks and an atomic commit.

**Goal:** Completar o aplicativo Mihon Desktop (JVM) com suporte a extensões online em APK (via módulo isolado `:extension-compat-jvm`), rede/Cloudflare leve sem Chromium, interface Compose Multiplatform completa (Biblioteca, Detalhes, Histórico, Atualizações, Explorar/Extensões, Backup `.tachibk`) e Leitor de Mangás (Paginado + Webtoon).

**Architecture:**
- **Sub-projeto 2 (Tasks 9–10):** Promover `NetworkHelper`, `HttpSource` e `ExtensionStoreRepositoryImpl` para `jvmCommonMain` com `JvmCookieJar` e `DesktopCloudflareInterceptor` leve; criar módulo isolado `:extension-compat-jvm` com parser AXML binário leve, tradução DEX → JAR (`de.femtopedia.dex2jar:dex-translator`), shims Android isolados (`Context`, `SharedPreferences`, `Uri`, `Base64`, `Html`, `Build`, `PreferenceScreen`) e `JvmExtensionLoader` / `JvmSourceManager`.
- **Sub-projeto 3 (Tasks 11–14):** Adicionar `org.jetbrains.compose` (`1.13.0`), criar `:desktopApp` conectado ao banco SQLite real (`:data`), `:core:backup`, `:source-local` e `:extension-compat-jvm`, construir a UI Desktop Material 3 completa + Leitor Compose Multiplatform (Paginado LTR/RTL + Webtoon + zoom + atalhos de teclado + sync de progresso no SQLite) e validar tudo com `./gradlew check`.

## Global Constraints

- Kotlin `2.5.0`, AGP `9.5.3`, Java `17`, Compose Multiplatform `1.13.0`.
- Zero stubs/shims de `android.*` em `:core:common`, `:domain`, `:data`, `:core:archive`, `:source-local` ou `:core:backup` (todos os shims Android para APKs ficam **exclusivamente** em `:extension-compat-jvm`).
- Sem empacotar Chromium/JCEF: Cloudflare no Desktop usa `JvmCookieJar` persistente + cookies importados / navegador ou WebView2 do SO.
- Compatibilidade 100% preservada com o app Android (`:app:compileDebugKotlin` e `./gradlew check` sempre verdes).
- Commits imperativos <= 72 caracteres, um assunto por commit, Spotless limpo.
