# Audit Rostomusic 1.14.0 — performance, lags, Material 3 Expressive

Audit fait le 2026-11-25 par lecture du code (19 300 lignes Kotlin), en s'appuyant sur le skill `m3-expressive` v4. Copie auditée : `Downloads\Rostomusic-1.14.0-source.zip`, extraite dans `C:\Users\arata\audit-rostomusic\`. Aucun fichier du projet n'a été modifié.

## ⚠️ Avant tout : le disque D:
`D:\Rostomusic-1.14.0-source.zip`, `D:\Rostomusic-source.zip` et le dossier `D:\Rostomusic-1.14.0-source\Rostomusic` sont **remplis de zéros**. Les fichiers ont la bonne taille, mais leur contenu est vide (par exemple `MainActivity.kt`), et le dossier a perdu des fichiers pendant l'audit (de 357 à 17). La copie de `Downloads` est intacte. Ne travaille pas depuis D: tant que le disque n'a pas été vérifié (`chkdsk D:`, câble ou clé USB), et garde une sauvegarde ailleurs.

## Verdict
La base est **déjà solide** : `MaterialExpressiveTheme` avec `MotionScheme.expressive()`, schéma de couleurs généré par l'algorithme Material (materialkolor SPEC_2025), échelle typographique M3 avec les styles *emphasized*, `ShortNavigationBar`, `ButtonGroup`, `LoadingIndicator`, `LinearWavyProgressIndicator`, carousel, `MaterialShapes`, predictive back, `key` sur toutes les listes, `collectAsStateWithLifecycle`, calculs de couleur de pochette hors du thread principal et mis en cache, R8 activé.

Les lags viennent de **5 points précis**, tous corrigeables avec de petits changements. Viennent ensuite 2 écarts au skill M3 et quelques enrichissements visuels optionnels.

---

## 1. Performance et lags (par ordre d'impact)

### P1 — Les contrôles du lecteur et le mini-lecteur se recomposent 5 fois par seconde ★★★
- **Où** : `ui/player/PlayerScreen.kt:146` (`val position by rememberPosition(...)`), lu dans le bloc `controls`. Même chose dans le mini-lecteur, `ui/player/PlayerComponents.kt:317`.
- **Cause** : `rememberPosition` met à jour la position toutes les 200ms (`PlayerComponents.kt:112-118`). Comme elle est lue dans le lambda `controls`, tout ce bloc est réévalué 5 fois par seconde : titre, artistes, barre, temps, transport, volume, groupes de boutons. La pochette n'est pas concernée. Le mini-lecteur, lui, se réévalue **entièrement** sur tous les écrans tant qu'un morceau joue.
- **Correctif minimal** : lire la position seulement là où elle sert.
  ```kotlin
  // PlayerScreen.kt : supprimer la ligne 146, puis déplacer les lignes 278-300 (barre + temps) dans :
  @Composable
  private fun PlayerProgress(song: Song, state: PlayerState, wave: FloatArray?, ink: Color, scheme: ColorScheme, details: …) {
      val app = LocalApp.current
      val position by rememberPosition(app.player, song.id)
      // … contenu actuel des lignes 278-300, inchangé
  }
  ```
  - `LyricsPage` (l.362) : lire `rememberPosition` dans `LyricsPage` au lieu de recevoir `positionMs`.
  - `BookmarksSheet` (l.388) : lire `app.player.position` à l'ouverture.
  - Mini-lecteur : même principe, sortir la ligne 332-333 (`WavyProgress`) dans un petit composable qui lit la position.

### P2 — L'accueil retrie toute la bibliothèque à chaque morceau ★★★
- **Où** : `ui/home/HomeScreen.kt:213, 222, 231, 256, 314, 631, 637, 828` et `ui/library/LibraryScreen.kt:610-612`.
- **Cause** : `remember(songs) { songs.filter{…}.sortedByDescending{…} }` s'exécute **sur le thread principal, pendant la composition**. Or `songs` est réémise à chaque fin de morceau, parce que `playCount` et `lastPlayed` sont mis à jour (`Daos.kt:35`). Avec quelques milliers de titres, cela fait 8 à 11 tris complets au moment du changement de morceau, d'où des saccades visibles.
- **Correctif minimal** : un seul helper, puis remplacer `remember(x) { … }` par `rememberOffMain(x, emptyList()) { … }` aux 11 endroits.
  ```kotlin
  /** Calcule hors du thread principal ; garde l'ancienne valeur pendant le calcul. */
  @Composable
  fun <K, T> rememberOffMain(key: K, initial: T, compute: (K) -> T): T =
      produceState(initial, key) { value = withContext(Dispatchers.Default) { compute(key) } }.value
  ```
  `SearchViewModel` et `HomeViewModel` font déjà ce calcul hors du thread principal (`flowOn(Dispatchers.Default)`) ; il suffit de faire pareil ici.

### P3 — Barres d'égaliseur : recomposition et relayout à chaque image ★★
- **Où** : `core/design/Components.kt:410-421` (`EqualizerBars`, affiché sur la ligne du morceau en cours, dans toutes les listes).
- **Cause** : `val v by t.animateFloat(…)` est lu en composition, puis passé à `fillMaxHeight(h)`, ce qui provoque recomposition, mesure et layout 60 à 120 fois par seconde.
- **Correctif** : lire l'animation dans la phase de dessin uniquement.
  ```kotlin
  val bars = if (animate) {
      val t = rememberInfiniteTransition(label = "eq")
      listOf(420, 560, 340).map { d -> t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(d, easing = LinearEasing), RepeatMode.Reverse), label = "bar") }
  } else null
  val still = floatArrayOf(0.45f, 0.8f, 0.6f)
  Canvas(modifier.size(18.dp)) {
      val gap = 2.dp.toPx(); val w = (size.width - 2 * gap) / 3
      for (i in 0..2) {
          val h = size.height * (bars?.get(i)?.value ?: still[i])
          drawRoundRect(color, Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(w / 2))
      }
  }
  ```

### P4 — Fond animé des paroles : recomposition à chaque image, même en « animations réduites » ★★
- **Où** : `ui/lyrics/LyricsPage.kt:212-214`.
- **Cause** : `val t by drift.animateFloat(…)` est lu en composition, ce qui recompose `LyricsBackdrop` à chaque image pendant toute la lecture des paroles. La transition tourne même quand `still` est vrai : la valeur est ignorée, mais les images continuent d'être produites.
- **Correctif** :
  ```kotlin
  val t = if (still) null else rememberInfiniteTransition(label = "backdrop")
      .animateFloat(0f, 1f, infiniteRepeatable(tween(18_000, easing = LinearEasing), RepeatMode.Reverse), label = "t")
  Canvas(Modifier.fillMaxSize()) {
      val p = t?.value ?: 0.5f
      // … dessin actuel inchangé
  }
  ```

### P5 — Flou de 48dp sur une vidéo plein écran ★★ (Android 12 et plus)
- **Où** : `ui/lyrics/LyricsPage.kt:209`, `MotionLayer(motion, Modifier.fillMaxSize().blur(48.dp))`.
- **Cause** : un `RenderEffect` de grand rayon recalculé à chaque image de la vidéo, en plein écran. C'est le plus coûteux pour le GPU, en particulier sur les téléphones milieu de gamme.
- **Options** (à mesurer) :
  - (a) ramener le rayon à 24dp ;
  - (b) flouter l'image fixe `motion.preview`, calculée une seule fois. À 48dp de flou, la vidéo ne se reconnaît presque plus de toute façon.

### P6 — Pas de profil de démarrage (baseline profile) ★★
- **Où** : `app/build.gradle.kts` (absent).
- **Cause** : l'app est installée hors Play Store, donc les profils fournis par Compose et Media3 ne sont **jamais installés**. Le premier lancement et les premiers défilements tournent alors en code non compilé à l'avance, d'où des saccades au démarrage et à l'ouverture des écrans.
- **Correctif en une ligne** : `implementation("androidx.profileinstaller:profileinstaller:1.4.1")`. Pour aller plus loin plus tard : un module Baseline Profile (Macrobenchmark) pour le code de l'app.

### P7 — Mesurer sur un build release ★
Compose est **beaucoup** plus lent en debug (sans R8, avec l'outillage de débogage). Il faut juger les lags avec `assembleRelease`. Pour mesurer avant et après les correctifs :
```powershell
adb shell dumpsys gfxinfo com.rostomusic.app reset
```
Joue 1 minute (lecteur ouvert, puis paroles, puis accueil), puis lance :
```powershell
adb shell dumpsys gfxinfo com.rostomusic.app
```
La ligne « Janky frames » donne le pourcentage d'images ratées. Le Layout Inspector d'Android Studio (compteurs de recomposition) montre P1 à P4 directement.

Optionnel, petit gain : la position avance par pas de 200ms, donc la barre de progression avance par à-coups. On peut l'interpoler en phase de dessin une fois P1 fait.

---

## 2. Conformité au skill M3 Expressive

### C1 — Le schéma de couleurs du lecteur ne garantit pas le contraste
- **Où** : `core/design/Theme.kt`, `materialScheme()` (utilisé par `AccentScope`).
- **Écart** :
  - `secondary` et `tertiary` sont obtenus par décalage HSL de l'accent ;
  - `onSecondaryContainer` et `onTertiaryContainer` reprennent `onAccentContainer`, une couleur calculée pour *un autre* conteneur.
  - Le skill (`system/color.md`) demande des rôles générés en **paires `x` / `onX`** par l'algorithme Material, sinon le contraste (4,5:1 et 3:1) et les niveaux de contraste ne sont plus garantis.
- **Correctif** : l'app utilise déjà materialkolor ailleurs. Générer le schéma comme `RostoTheme` le fait, puis ne remplacer que les surfaces par celles de l'app :
  ```kotlin
  com.materialkolor.dynamicColorScheme(seedColor = c.accent, isDark = c.isDark, isAmoled = false,
      style = com.materialkolor.PaletteStyle.TonalSpot, specVersion = com.materialkolor.dynamiccolor.ColorSpec.SpecVersion.SPEC_2025)
      .copy(background = c.background, surface = c.card /* … surfaces actuelles … */)
  ```

### C2 — « Animations réduites » lu une seule fois
`Theme.kt` lit `ANIMATOR_DURATION_SCALE` dans un `remember {}` : si l'utilisateur change le réglage système pendant que l'app tourne, l'app ne le voit pas avant un redémarrage. C'est mineur, à relire dans `onResume` si l'on veut être strict (`foundations/accessibility.md`).

### Divers
Le README annonce la police Plus Jakarta Sans, mais l'app embarque Google Sans Flex (`res/font/google_sans_flex.ttf`). Il faut mettre à jour le README et les mentions de licence.

---

## 3. Enrichissement visuel M3 Expressive (optionnel, par rapport effet/effort)

| # | Idée | Spec du skill | Effort |
|---|---|---|---|
| E1 | **Listes Expressive dans les Réglages et la file d'attente** : groupes arrondis (16dp à l'extérieur, 4dp à l'intérieur, 2dp entre items), items en 16/10dp, morph des coins à 16dp quand l'item est sélectionné | `components/lists/SPECS.md` (List item Expressive, shape morphing) | Petit à moyen |
| E2 | **En-tête d'album, d'artiste et de playlist en `LargeFlexibleTopAppBar`** au lieu du repli fait maison (`CollectionScreen.kt:338`) : 120dp, titre en Display Small, padding de 16dp, se replie au défilement | `components/app-bars/SPECS.md` ; `patterns/architecture-rules.md` (« ne pas recréer un composant natif ») | Moyen |
| E3 | **Tirer pour rescanner** la bibliothèque, avec le `LoadingIndicator` Expressive (48dp, forme de 38dp) | `components/loading-indicator/SPECS.md` | Petit |
| E4 | **Mise en page adaptative** : à partir de 600dp (Medium), un navigation rail replié (96dp) au lieu de la barre du bas. À partir de 840dp (Expanded), le lecteur en 2 panes (pochette et contrôles, plus file d'attente ou paroles dans un *supporting pane* de 360dp). Aujourd'hui, seul le rail modal existe | `patterns/breakpoints.md`, `foundations/layout.md` | Grand (tablettes et pliables uniquement) |
| E5 | **Avatars d'artistes en `MaterialShapes`** (Cookie, Clover). `cookie9()` existe déjà dans `Components.kt:822`. À utiliser avec retenue et de façon cohérente | `system/shapes-expressive.md`, `foundations/usability-expressive.md` (formes uniformes) | Petit |

Ce que je **ne** recommande pas : multiplier les effets (flous, vidéos, morphs) sur un même écran. Le skill (`usability-expressive.md`) prévient que trop de tactiques Expressive en même temps distraient, et c'est aussi la principale source de coût GPU ici.

---

## 4. Ordre conseillé
1. Sauvegarder le projet hors de D:.
2. P1, P2, P3, P4 : environ 1 heure, gain le plus visible, aucun changement visuel.
3. P6 (une ligne), puis mesurer en release (P7).
4. C1 (contraste du lecteur).
5. P5 selon la mesure, puis E1 et E3 si tu veux du visuel rapidement ; E2 et E4 ensuite.

## Correctifs appliqués (2026-11-25)
Livrés dans `Rostomusic-1.14.0-optimise-source.zip`. Le comportement et l'apparence sont inchangés.

| Correctif | Fichiers |
|---|---|
| P1 : position lue seulement dans `PlayerProgress` (nouveau), `MiniProgress` (nouveau), la page des paroles et la feuille des marque-pages. Celle-ci suit toujours la position en direct | `ui/player/PlayerScreen.kt`, `ui/player/PlayerComponents.kt` |
| P2 : `rememberOffMain` (nouveau, `ui/common/OffMain.kt`) à la place de `remember` pour les 14 calculs sur toute la bibliothèque. Le premier calcul reste immédiat pour que rien n'apparaisse en retard ; les mises à jour suivantes passent sur `Dispatchers.Default` | `ui/home/HomeScreen.kt`, `ui/library/LibraryScreen.kt` |
| P3 : barres d'égaliseur dessinées dans un `Canvas`, hauteur lue en phase de dessin | `core/design/Components.kt` |
| P4 : fond des paroles animé en phase de dessin, à l'arrêt en « animations réduites » | `ui/lyrics/LyricsPage.kt` |
| P6 : `androidx.profileinstaller:profileinstaller:1.4.1` | `app/build.gradle.kts` |

| M1 : une pochette ou une bannière animée est **enregistrée dès sa première lecture** (`saveSoon`), au lieu d'attendre le passage en arrière-plan sur toute la bibliothèque. Elle respecte « Wi-Fi seulement », fait au plus 2 téléchargements à la fois, et `download()` empêche tout doublon avec le passage en arrière-plan. Les lectures suivantes se font depuis le téléphone, hors ligne compris | `data/apple/MotionArtwork.kt`, `ui/common/Motion.kt` |
| M2 : au plus **2 vidéos à la fois dans les grilles et cartes** (`MotionSlots`, qui existait mais était désactivé). Une tuile sans place garde l'image fixe d'Apple et démarre dès qu'une place se libère. La pochette du lecteur, les bannières et les `cover.mp4` personnels jouent toujours | `core/design/MotionVideo.kt` |

Non appliqués : P5 (flou de la vidéo, à mesurer d'abord), C1, C2 et les enrichissements visuels.

Limites connues pour les animations :
- Si l'espace réservé est plein, une vidéo partiellement effacée peut encore passer pour « enregistrée » (seule la playlist est vérifiée) et ne plus se lire hors ligne. Il suffit de la revoir une fois en ligne.
- Une tuile chargée en avance juste hors de l'écran peut occuper une des 2 places.
- Les photos d'artistes passent par le cache d'images de 256 Mo partagé avec les pochettes.

Pour compiler : ouvre le dossier `Rostomusic` dans Android Studio, attends la synchronisation Gradle, puis lance *Build › Generate App Bundles or APKs › Generate APKs*. Choisis la variante **release** pour juger les lags.

## Non vérifié
Le projet n'a pas été compilé ni lancé sur un téléphone, et aucun profilage n'a été fait : les impacts sont estimés à partir du code. Les écrans n'ont pas été revus visuellement (pas de captures). Les numéros de ligne correspondent à la 1.14.0 de `Downloads`.
