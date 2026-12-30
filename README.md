# OutlawHorses

## Budowanie
Maven (`mvn package`, JDK 21) albo GitHub: wgraj zawartość folderu do nowego repozytorium, Actions -> build -> artefakt.

## Struktura
src/main/java/pl/outlawrp/horses - kod; src/main/resources - config.yml, plugin.yml; resourcepack - modele i tekstury.

## Ustawienie
1. `/stajnia setstable` (przy stajni), `/stajnia setpreview` (platforma podglądu)
2. NPC: FancyNpcs `/npc action stajenny RIGHT_CLICK add console_command kon stajenny {player}`
   (paser: `kon paser {player}`), albo `/stajnia bindnpc stajenny <nazwa lub ID Citizens>`, albo `/stajnia setnpc stajenny`
   (użyj tylko jednego sposobu dla danego NPC)
3. Vault + plugin ekonomii muszą być włączone

## Gra
- PPM: wsiądź (cudzy siodło dla dwojga: drugie miejsce). Shift+PPM: statystyki i juki. E w siodle: juki.
- Smycz + PPM na swoim koniu: uwiąż na linie.
- Przy parkingu: F chowa konia, Shift+F wyciąga. Menu parkingu pozwala udostępnić konia.
- Kradzież: nasenna kostka cukru (od pasera) + PPM na cudzym koniu; losowa minigra.
- Moje konie: wygląd, sprzedaż stajennemu, targ, udostępnianie, odstawienie.
- /umiejetnosci, /konie

## Admin
/stajnia parking add|remove ID, poziom NICK set|add N|reset, daj whistle|treat|sugar NICK,
resetsmaczek NICK, respawn NICK, reload

## OutlawSheriff
Ustaw w jego config.yml `wanted.decay-minutes: 3`, żeby gwiazdki znikały w ok. 15 minut.

## Tekstury
Gotowe PNG są w resourcepack/assets/outlawhorses/textures. Własne wklej pod te same nazwy:
textures/item (przedmioty), textures/entity/equipment/horse_saddle i horse_body (wygląd na koniu, 64x64).
