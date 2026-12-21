# Roadmap — AC Pocket Launcher (ex-AC Mod Validator)

Objetivo: transformar o app em um launcher prático e leve para **Assetto Corsa 1.16.3 (x64)** no Android (foco inicial: Poco F1 / Snapdragon 845 / Adreno 630 / 6 GB RAM), reduzindo ao máximo a dependência de ajustes manuais.

## Fase 1 — Mini "Content Manager" ✅ COMPLETA (v1.4.0)
- [x] App Android Kotlin (ViewBinding, sem NDK, compila via GitHub Actions)
- [x] Validação offline de `.zip`, `.7z` e `.rar` (RAR4) em stream (sem carregar `.kn5`/`.dds` na RAM)
- [x] Descompactador de `data.acd` em memória (`AcdUnpacker.kt`)
- [x] Detecção de `VERSION=extended-2`, `driver3d.ini`, `drivetrain.ini`, `flames.ini`, `surfaces.ini`, `fast_lane.ai`, layouts (`models_<layout>.ini`) e `sfx/<pasta>.bank`
- [x] **Analisador de `log.txt`** com diagnóstico em português dos crashes mais comuns
- [x] **Leitor automático de `content/`** (`ContentScanner.kt`, permissão salva via SAF; recarrega ao abrir o app)
- [x] **Gerador de `race.ini`** com menus suspensos (ou manual)
- [x] **Auto-Fix `data.acd`** (`AcdAutoFixer.kt` → gera `<carro>_data_fixed.zip` com `VERSION=2` e `flames.ini.bak`)
- [x] **Presets `video.ini` SD845** (`854×480`, `960×540`, `1280×720`) e **`controls.ini` limpo** (Teclado Setas / WASD / Xbox 360 Stick)
- [x] Botão **Copiar** relatório / `.ini`

## Fase 2 — Lançamento integrado (caminho avançado — com notebook)
- [ ] Atalho rápido para lançar container no GameHub / Winlator com `race.ini` pronto
- [ ] Estudo e protótipo de runtime próprio embutido (Wine/Proton + Box64/FEX + DXVK 2.3.1 Async + Turnip/Rutabaga)

## Fase 3 — Polimento
- [ ] Suporte nativo a **RAR5** via `libarchive` (NDK)
- [ ] Troca rápida de idioma (`en.ini`)
