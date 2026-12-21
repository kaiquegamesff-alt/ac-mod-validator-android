# AC Mod Validator (Android)

App Android offline (Kotlin) para validar mods do **Assetto Corsa 1.16.3**, analisar crashes no **`log.txt`** e gerar **`race.ini`** direto no celular.

## Recursos (v1.2.0)
- **Validar mod (`.zip` / `.7z` / `.rar` RAR4):** checa integridade, `data.acd`, `VERSION=extended-2`, `driver3d.ini`, `drivetrain.ini`, `flames.ini`, `sfx/<pasta>.bank`, `data/surfaces.ini`, `ai/fast_lane.ai` e **layouts** (`models_*.ini`).
- **Analisar `log.txt`:** lê o último log do jogo e traduz o crash para português com a solução direta.
- **Gerar `race.ini`:** cria um `race.ini` limpo pronto para salvar no container (ou copiar).
- **Copiar relatório:** copia qualquer saída (validação, log ou `race.ini`) com um toque.

Veja o planejamento completo em [ROADMAP.md](ROADMAP.md).

## Como baixar o APK
1. Abra a aba **Actions** no repositório.
2. Clique no workflow **Build Debug APK** mais recente.
3. Em **Artifacts**, baixe **AC-Mod-Validator-APK** e instale o `app-debug.apk`.
