# Sincronização por Pasta (`.tachibk` / Syncthing) no Mihon Desktop

## Intent & Why

Manter a biblioteca de mangás, categorias, capítulos lidos, última página lida e histórico sincronizados entre o celular (**Mihon oficial** no Android) e o PC (**`desktopApp`** no Windows) usando uma solução **self-hosted e sem login OAuth**.

## Goals, Non-Goals & Anti-Goals

- **Goals:**
  - Reaproveitar o formato `.tachibk` e o motor KMP de [core/backup](../../../core/backup) (`BackupCreator` e `BackupRestorer` com `isSync = true`).
  - Importar/mesclar automaticamente backups mais recentes vindos do celular (ex.: pasta sincronizada via Syncthing) ao abrir o app ou sob demanda.
  - Exportar automaticamente o estado atualizado do PC para a mesma pasta (ao sair do leitor, ao fechar o app ou sob demanda) sem sobrescrever os backups do celular e sem gerar conflitos no Syncthing.
  - Funcionar offline/sem servidor HTTP e sem criar credenciais em nuvem.
- **Non-Goals:**
  - Não altera o app Android (o usuário usa o Mihon oficial no celular com Syncthing-Fork).
  - Não sincroniza configurações locais de dispositivo (tema, janela, preferências específicas do Android).
- **Anti-Goals:**
  - Nunca apagar backups `.tachibk` do usuário na pasta sincronizada.
  - Nunca travar a inicialização da UI ou quebrar o app se a pasta estiver indisponível/desmontada.
  - Nunca ler arquivos temporários do Syncthing (`.syncthing.*.tmp`) como se fossem backups completos.

## Approaches Considered

1. **Syncthing / Pasta sincronizada no `desktopApp` (Escolhida):**
   - *Como:* `desktopApp` observa/usa uma pasta local sincronizada pelo Syncthing (ou SMB/Drive Desktop), fazendo merge automático dos `.tachibk` mais recentes e gravando um snapshot próprio (`mihon-desktop-sync.tachibk`).
   - *Trade-off:* Zero login, zero servidor HTTP, compatível com Mihon oficial; no celular, voltar do PC exige tocar em *Restaurar backup* no Mihon oficial (limitação do app oficial).
2. **WebDAV self-hosted direto no `desktopApp`:**
   - *Trade-off:* Dispensa cliente extra no Windows, mas exige manter um servidor WebDAV (Docker) + FolderSync no celular.
3. **API HTTP própria / SyncYomi ou Google Drive API:**
   - *Trade-off:* API própria não conversa com o Mihon oficial; Google Drive API exige projeto e credencial OAuth no Google Cloud Console.

## Design

### 1. `FolderSyncManager` (`desktopApp/src/main/kotlin/mihon/desktop/sync/FolderSyncManager.kt`)

- **Preferências (`preferenceStore`):**
  - `desktop_folder_sync_enabled` (`Boolean`, padrão `false`)
  - `desktop_folder_sync_dir` (`String`, padrão `""`)
  - `desktop_folder_sync_last_imported_sig` (`String`, formato `<nome>|<lastModified>|<tamanho>`)
  - `desktop_folder_sync_last_exported_sig` (`String`, formato `<nome>|<lastModified>|<tamanho>`)
  - `desktop_folder_sync_last_sync_at` (`Long`, epoch ms)
- **Fluxo de Pull (Import/Merge):**
  - Lista arquivos `*.tachibk` na pasta configurada, ignorando ocultos/temporários (`.syncthing.*`, `*.tmp`) e ignorando `mihon-desktop-sync.tachibk` quando sua assinatura bater com `last_exported_sig`.
  - Seleciona o `.tachibk` mais recente (`lastModified`) cuja assinatura seja diferente de `last_imported_sig`.
  - Executa `BackupRestorer` com `isSync = true` e `RestoreOptions(libraryEntries = true, categories = true, appSettings = false, extensionRepoSettings = true, sourceSettings = false)`.
  - Salva a assinatura importada e atualiza o estado observável (`StateFlow<FolderSyncState>`).
- **Fluxo de Push (Export atômico):**
  - Gera o backup com `BackupOptions(libraryEntries = true, categories = true, chapters = true, tracking = true, history = true, readEntries = true, appSettings = false, sourceSettings = false, extensionRepoSettings = true)`.
  - Escreve primeiro em `mihon-desktop-sync.tachibk.tmp` (extensão `.tmp` ignorada por leitores `.tachibk`) e renomeia atomicamente para `mihon-desktop-sync.tachibk`.
  - Salva `last_exported_sig` para evitar reimportar o próprio arquivo.
- **Concorrência:** todas as operações passam por um `Mutex` interno.
- **Gatilhos:**
  - **Ao abrir o app (`Main.kt` / `MihonDesktopApp`):** executa `syncOnStartup()` em `Dispatchers.IO` (pull se houver arquivo mais novo).
  - **Ao fechar o leitor (`ReaderScreen`) e ao fechar a janela (`Main.kt`):** executa `exportSnapshotIfEnabled()` (no fechamento com timeout curto para não travar a saída).
  - **Manual (`SettingsScreen`):** botão **Sincronizar agora** executa pull + push imediatamente.

### 2. Seleção de Pasta (`FileDialogs.chooseDirectory`)

- Adiciona `chooseDirectory(title, initialDir)` em `FileDialogs.kt` usando `JFileChooser` (`DIRECTORIES_ONLY`) para o usuário escolher a pasta do Syncthing de forma nativa no Windows.

### 3. UI em `SettingsScreen.kt`

- Novo card **"Sincronização por Pasta (Syncthing / Self-Hosted)"** com:
  - Switch para ativar/desativar sincronização automática.
  - Exibição da pasta configurada + botões **Escolher pasta** e **Abrir pasta**.
  - Botão **Sincronizar agora** + barra de progresso quando ocupado + status do último sync (ou mensagem de erro).

### 4. Testes

- Testes unitários em `desktopApp/src/test/.../FolderSyncManagerTest.kt` cobrindo:
  - Ignorar `.syncthing.*.tmp` e arquivos já importados/exportados.
  - Importar e mesclar `.tachibk` mais recente (simulando backup vindo do celular).
  - Exportar `mihon-desktop-sync.tachibk` de forma atômica sem sobrescrever backups do celular.
  - Comportamento seguro quando a pasta não existe ou sync está desativado.
