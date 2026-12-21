# Roadmap — AC Pocket Launcher (ex-AC Mod Validator)

Objetivo: transformar o app em um launcher prático e leve para **Assetto Corsa 1.16.3 (x64)** no Android (foco inicial: Poco F1 / Snapdragon 845 / Adreno 630 / 6 GB RAM), reduzindo ao máximo a dependência de ajustes manuais.

## Já concluído (v1.0.0 – v1.1.0)
- [x] App Android Kotlin (ViewBinding, sem NDK, compila via GitHub Actions)
- [x] Validação offline de `.zip`, `.7z` e `.rar` (RAR4) em stream (sem carregar `.kn5`/`.dds` na RAM)
- [x] Descompactador de `data.acd` em memória (`AcdUnpacker.kt`)
- [x] Detecção de `VERSION=extended-2`, `driver3d.ini`, `drivetrain.ini`, `flames.ini`, `surfaces.ini`, `fast_lane.ai`
- [x] Botão **Copiar relatório**

## Fase 1 — Mini "Content Manager" (v1.2.0 — em andamento)
- [x] Detecção automática de **layouts de pista** (`models_<layout>.ini`)
- [x] Checagem de **`sfx/<pasta>.bank`** (evita crash `CarAvatar::resetMultVolume`)
- [x] **Analisador de `log.txt`** com diagnóstico em português dos crashes mais comuns
- [x] **Gerador rápido de `race.ini`** (carro, skin, pista, layout e spawn `PIT`/`START`)
- [ ] Leitura direta da pasta `content/` via SAF (`OpenDocumentTree`) para listar carros, skins, pistas e layouts automaticamente
- [ ] Botão **Auto-Fix** para descompactar `data.acd`, ajustar `VERSION=extended-2` → `VERSION=2` e renomear `flames.ini` → `.bak`
- [ ] Presets de `video.ini` (SD845: `854×480` / `960×540`) e `controls.ini` limpo

## Fase 2 — Lançamento integrado (caminho avançado)
- [ ] Atalho rápido para lançar container no GameHub / Winlator com `race.ini` pronto
- [ ] Estudo e protótipo de runtime próprio embutido (Wine/Proton + Box64/FEX + DXVK 2.3.1 Async + Turnip/Rutabaga) — etapa a ser desenvolvida com notebook para compilar e depurar nativamente

## Fase 3 — Polimento
- [ ] Suporte nativo a **RAR5** via `libarchive` (NDK)
- [ ] Backup/restore da pasta `cfg/` e troca rápida de idioma (`en.ini`)
