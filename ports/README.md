# Порты

Мод в корне репозитория — NeoForge 1.21.1, он же исходник для всех остальных сборок. Здесь отдельная сборка Gradle,
которая берёт `../src` и кладёт поверх него файлы порта: файл с тем же именем заменяет общий.

| Порт | Minecraft | Загрузчик | Java | Слои поверх `src` |
|---|---|---|---|---|
| (корень) | 1.21.1 | NeoForge | 21 | |
| `fabric-1.21.1` | 1.21.1 | Fabric | 21 | `fabric` |
| `forge-1.20.1` | 1.20.1 | Forge | 17 | `1.20` |
| `fabric-1.20.1` | 1.20.1 | Fabric | 17 | `1.20`, `fabric` |
| `neoforge-26.4` | 26.4 | NeoForge (бета) | 25 | `26` |
| `fabric-26.4` | 26.4 | Fabric | 25 | `26` |

Поверх них у каждого порта ещё своя папка. Нужные JDK Gradle скачивает сам.

```powershell
.\gradlew build                  # корень
.\gradlew -p ports build         # все порты: ports/<порт>/build/libs
.\gradlew -p ports :forge-1.20.1:runClient
```

## Где что меняется

- `Mc`, `Stacks`, `VanillaScreen`, `Armor`, `McDemo` — то, что в другой версии игры устроено иначе.
- `Platform`, `Wire`, `Chest3DConfig` и классы `*Mod` / `*Client` — загрузчик.
- `26/renames.gradle` — что в 26 только называется иначе: замены по строкам общих исходников.
- Сервер не должен загружать клиентские классы. Ему видны `Rummage`, `Stacks`, `Wire` и `*Mod`; `Mc` и `Platform` — только клиенту.

Новое пишется в `../src` и попадает во все сборки; что не собралось у порта — в его слой.

## Проверка

```bash
tools/demo.sh forge-1.20.1       # демо-прогон порта; без имени — корень
tools/together.sh forge-1.20.1   # сервер и два игрока
PROD=1 tools/demo.sh fabric-1.20.1 -Pchest3d_shaders=true   # готовый jar в обычной игре с Iris и Sodium (только Fabric)
tools/all.sh                     # всё это подряд
python tools/sheet.py ports/forge-1.20.1/run-demo           # скриншоты одним листом
```

## Отличия

- Настройки из меню игры открываются только на NeoForge. На Forge и Fabric — файл в `config/`.
- На Fabric броня модов со своим рендером лежит обычной моделью со своими текстурами.
