# Mace Dive Only

Отдельный Meteor addon, в котором лежит только `MaceDive`.

Смысл простой: не таскать весь кастомный Meteor ради одного модуля. Кидаешь этот jar рядом с обычным Meteor Client, запускаешь клиент и получаешь только один модуль.

## Что внутри

- `MaceDiveOnlyAddon` - entrypoint аддона.
- `MaceDive` - сам модуль.
- Никаких Hats, TNT Aura, Visuals, PremiumESP и прочего мусора.

## Требования

- Minecraft `1.21.11`
- Fabric Loader
- Meteor Client
- Java `21+`

Важно: это именно Meteor addon. Без Meteor Client он не запустится.

## Сборка

```bash
./gradlew build
```

Готовый файл будет тут:

```text
build/libs/mace-dive-only-0.1.0.jar
```

## Установка

Кидаешь в `.minecraft/mods`:

```text
meteor-client-*.jar
mace-dive-only-0.1.0.jar
```

Если у тебя стоит кастомный Meteor, где `MaceDive` уже встроен, будет дубль модуля. Для нормального теста оставь обычный Meteor + этот аддон.

## Быстрый тест

1. Запусти клиент.
2. Открой Meteor GUI.
3. Найди `Mace Dive` в Combat.
4. Включи и тестируй.

## Где лежит jar у меня

Локальная сборка:

```text
/home/lev_usach/Code/mace-dive-only-addon/build/libs/mace-dive-only-0.1.0.jar
```

Уже закинуто в Prism:

```text
/home/lev_usach/PrLau/PrismLauncher-Linux-Qt6-Portable-11.0.2/instances/meteor + meteorist/minecraft/mods/mace-dive-only-0.1.0.jar
```

## Разработка

Главный файл:

```text
src/main/java/dev/levusach/macediveonly/modules/MaceDive.java
```

Если правишь основной `MaceDive` в кастомном Meteor, потом можно просто перенести файл сюда и поменять package на:

```java
package dev.levusach.macediveonly.modules;
```

После этого:

```bash
./gradlew build
```

И всё, новый отдельный jar готов.
