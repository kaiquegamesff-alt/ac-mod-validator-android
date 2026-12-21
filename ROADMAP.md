# Roadmap — AC Pocket Launcher (ex-AC Mod Validator)

Objetivo: transformar o app em um launcher prático e leve para **Assetto Corsa 1.16.3 (x64)** no Android (foco inicial: Poco F1 / Snapdragon 845 / Adreno 630 / 6 GB RAM), reduzindo ao máximo a dependência de ajustes manuais.

## Já concluído (v1.0.0 – v1.3.0)
- [x] App Android Kotlin (ViewBinding, sem NDK, compila via GitHub Actions)
- [x] Validação offline de `.zip`, `.7z` e `.rar` (RAR4) em stream (sem carregar `.kn5`/`.dds` na RAM)
- [x] Descompactador de `data.acd` em memória (`AcdUnpacker.kt`)
- [x] Detecção de `VERSION=extended-2`, `driver3d.ini`, `drivetrain.ini`, `flames.ini`, `surfaces.ini`, `fast_lane.ai`, layouts (`models_<layout>.ini`) e `sfx/<pasta>.bank`
- [x] **Analisador de `log.txt`** com diagnóstico em português dos crashes mais comuns
- [x] **Leitor de pasta `content/`** (`ContentScanner.kt`, salvo via SAF) com checagem de `.bank` e detecção de carros, skins, pistas e layouts
- [x] **Gerador de `race.ini`** com menus suspensos (ou manual) e **presets de `video.ini`** para SD845 (`854×480`, `960×540`, `1280×720`)
- [x] Botão **Copiar** relatório / `.ini`

## Fase 1 — Finalização
- [ ] Botão **Auto-Fix** para descompactar `data.acd`, ajustar `VERSION=extended-2` → `VERSION=2` e renomear `flames.ini` → `.bak`
- [ ] Gerador/backup de `controls.ini` limpo

## Fase 2 — Lançamento integrado (caminho avançado)
- [ ] Atalho rápido para lançar container no GameHub / Winlator com `race.ini` pronto
- [ ] Runtime próprio embutido (Wine/Proton + Box64/FEX + DXVK 2.3.1 Async + Turnip/Rutabaga) — etapa a ser desenvolvida com notebook

## Fase 3 — Polimento
- [ ] Suporte nativo a **RAR5** via `libarchive` (NDK)
- [ ] Troca rápida de idioma (`en.ini`)
