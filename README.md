# levusach's meteor client

отдельный meteor addon, в котором есть `Mace Dive`.

## установка

нужен:

- minecraft `1.21.11`
- fabric loader
- meteor client
- java `21+`

кидаешь в `mods`:

```text
meteor-client-*.jar
levusachs-meteor-client-0.1.0.jar
```

запускаешь игру, открываешь meteor gui, заходишь в `Combat` и включаешь `Mace Dive`.

## сборка

```bash
./gradlew build
```

готовый jar будет тут:

```text
build/libs/levusachs-meteor-client-0.1.0.jar
```

## что делает

цикл примерно такой:

```text
цель -> элитры -> взлёт -> пикирование -> нагрудник -> булава -> удар -> обратно элитры
```

есть два режима:

- `Rage` - быстрый режим
- `Legit` - режим без silent, камера реально поворачивается

## настройки

### general

`mode`

режим модуля.

- `Rage` - быстрее и агрессивнее
- `Legit` - плавнее, без silent

`target-range`

радиус поиска цели.

`attack-range`

дистанция удара. если маленькая - будет часто мисать. если слишком большая - будет пробовать бить рано.

`rage-extra-attack-range`

дополнительный range для `Rage`, чтобы не пролетать цель на скорости.

`rage-silent`

silent rotations в `Rage`.

- `true` - повороты отправляются серверу
- `false` - всё идёт через видимую камеру

если на сервере есть проблемы с ротациями, выключай.

`rage-predict-ticks`

предикт цели в тиках. больше = сильнее ведёт по движению цели.

`rage-ping-compensation`

учёт пинга. модуль раньше начинает подготовку и восстановление.

`rage-ping-factor`

сила учёта пинга.

`rage-max-ping-lead-ticks`

максимум тиков, которые модуль может добавить из-за пинга.

`rage-max-ground-lead`

дополнительный запас до земли из-за пинга.

`prep-range`

дистанция подготовки удара. на этой дистанции модуль начинает готовить нагрудник/булаву.

если свапается поздно - подними. если слишком рано снимает элитры - уменьши.

`height`

высота перед пикированием.

### targeting

`target-mode`

как выбирать цель.

`entities`

кого атаковать. обычно игроки.

`priority`

приоритет цели.

`target-scan-interval`

как часто искать новую цель.

`ignore-friends`

не атаковать друзей meteor.

`ignore-creative`

не атаковать creative игроков.

`ignore-named`

игнорировать named entities.

### movement

`ascend-speed`

скорость вверх.

`ascend-horizontal-speed`

горизонтальная скорость во время подъёма.

`dive-speed`

скорость вниз.

`horizontal-speed`

скорость к цели.

`retarget-delay`

задержка перед новым циклом после удара.

`use-rockets`

использовать фейерверки.

`rocket-delay`

задержка между фейерверками.

`rocket-after-hit`

разрешить фейерверк сразу после удара.

`rage-rocket-delay`

задержка между фейерверками в `Rage`.

`elytra-swap-delay`

сколько тиков держать нагрудник после атаки перед возвратом элитр.

`chestplate-lead-ticks`

задержка между свапом нагрудника и ударом. для быстрого режима обычно `0`.

`attack-spam-ticks`

сколько тиков держать окно атаки.

`climb-pitch`

угол камеры при взлёте.

`rotate-while-flying`

поворачиваться к цели во время полёта.

`rotation-speed`

скорость видимого поворота камеры.

`safety-ground-distance`

дистанция до земли, на которой модуль уходит в сейв.

если разбиваешься - увеличь. если слишком рано отменяет удар - уменьши.

### legit

`legit-slow-rotate`

плавные повороты камеры в `Legit`.

`legit-reaction-min`

минимальная задержка реакции.

`legit-reaction-max`

максимальная задержка реакции.

`legit-attack-interval`

задержка между попытками удара в `Legit`.

`legit-rotate-speed`

максимальная скорость поворота камеры в `Legit`.

`legit-rotate-acceleration`

ускорение поворота. отвечает за то, насколько быстро камера набирает скорость.

`legit-miss-chance`

шанс специально промахнуться.

`legit-jitter`

маленький шум камеры.

### inventory

`chestplate`

какой нагрудник использовать.

`armor-sync-extra-ticks`

дополнительное ожидание синка брони с сервером.

если свапы поздние - уменьши. если сервер не успевает принимать броню - увеличь.

`close-inventory`

отправлять close inventory после свапов.

### debug

`debug`

пишет диагностику в `latest.log`.

`debug-interval`

как часто писать повторяющиеся debug строки.

## стартовый конфиг

```text
mode = Legit
attack-range = 3.35
prep-range = 6.4
height = 24
use-rockets = true
rocket-delay = 24
safety-ground-distance = 7
legit-slow-rotate = true
legit-reaction-min = 0
legit-reaction-max = 2
legit-attack-interval = 5
legit-rotate-speed = 22
legit-rotate-acceleration = 6
legit-miss-chance = 0
legit-jitter = 0.02
armor-sync-extra-ticks = 3
```

## если не работает

включай:

```text
debug = true
```

потом смотри:

```text
.minecraft/logs/latest.log
```

строки модуля начинаются с:

```text
[MaceDive]
```
