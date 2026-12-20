# oTVo — contexte projet

Fork Android TV/mobile d'ARVIO (Kotlin, Jetpack Compose + tv-material3, Hilt, Media3/ExoPlayer, Coil).
Branche de travail `refonte-ui`. Identité : **oTVo**, `applicationId = com.otvo.player` (namespace Kotlin `com.arflix.tv` inchangé), APK sideload `oTVo.apk`.
- **Marque visible** : `app_name` et tous les textes affichés disent « oTVo » (ressources `values*/` et littéraux Kotlin). Les identités réseau restent « ARVIO »
  (User-Agent, `X-Plex-Product`, client Jellyfin/Subsonic, nom d'appareil Telegram) : ne pas les renommer, des serveurs tiers s'en servent.
  Noms internes inchangés (`R.drawable.arvio_loading_logo`, `ic_arvio_wordmark`, `ic_arvio`, enum `ReleaseCalendarSource.ARVIO`, clés de préférences).
- **Visuels** générés depuis `%USERPROFILE%\Pictures\otvo.jpg` (logo rouge #A50D1E sur noir) : `mipmap-*/ic_launcher*.png` (fond adaptatif
  `@color/ic_launcher_background`, monochrome = premier plan), bannière TV `drawable-xhdpi/app_banner.webp` (640x360), `arvio_loading_logo.webp`,
  wordmark et icône calendrier en raster (`drawable-nodpi`). Pour les régénérer, refaire un script Pillow équivalent plutôt que retoucher à la main.
- `google-services.json` contient une entrée `com.otvo.player` (sinon le plugin Google Services refuse de compiler).
Ne pas lancer de build Gradle sauf demande explicite. Code source : `app/src/main/kotlin/com/arflix/tv/`.

## Architecture
- `MainActivity.kt` : `dispatchKeyEvent` (mappe Haut/Bas sur la navigation latérale quand `SideNavigation.focusOwner` est posé).
- `navigation/AppNavigation.kt` : routes. `ui/components/` : `Sidebar`, `AppTopBar`, `NavigationVisibility.kt` (`SideNavigation`, `pendingSports`).
- `data/repository/IptvRepository.kt` (~13,6k lignes) : playlists, XMLTV, Xtream/Stalker, caches.
  `IptvEpgIndex.kt` (SQLite, `replaceChannels`/`loadNowNext`) et `IptvChannelStore.kt` (chaînes paginées des grandes listes).
- `ui/screens/tv/TvViewModel.kt` : état TV, synchro EPG (`startCompleteEpgBackfill`, `mergeNowNext`).
- `ui/screens/tv/live/` : `LiveTvScreen.kt` (~6,4k lignes, écran TV + plein écran), `EpgGrid`, `MiniPlayer` (Hero), `LiveSidePanel`, `CategorySidebar`, `SportsGuidePane`, `LiveNowSections`.

## Règles en place
- **Paliers matériels** `util/PerformanceMode.kt` (`PerformanceTier` LITE/BALANCED/FULL, AUTO selon RAM/CPU/GPU) :
  LITE = aucun appel externe d'illustration, sections dynamiques retirées ; BALANCED = concurrence 2 ; FULL = 3.
  Toujours lire `PerformanceMode.tier` avant tout appel réseau/cache coûteux.
- **Accès à la navigation latérale** : flèche gauche (DPAD_LEFT) depuis l'élément le plus à gauche d'une zone amène le focus sur la pilule
  (Accueil : 1re affiche d'une rangée ; Films/Séries : d'abord le panneau Catégories (`focusCategoriesOrSidebar`), puis la pilule au 2e appui ; Réglages : liste des sections — on y arrive directement (`Zone.SECTION`), OK sur l'icône Réglages y renvoie, la pilule est dessinée après le contenu ;
  TV : liste des catégories `CategorySidebar.onMoveLeft` ; fiche détail Films/Séries : **aucune pilule** (ni `AppTopBar` ni état sidebar dans `DetailsScreen`), Gauche au 1er élément est absorbée, Haut sur les boutons ne sort pas, seul Retour quitte ; focus initial sur Lire (`FocusSection.BUTTONS`, index 0), marges du contenu symétriques sans réserve de pilule). Retour y mène toujours aussi (`EXIT_TV`). Haut dans la TV s'arrête à la recherche.
  En plein écran TV, Gauche reste réservée au `LiveSidePanel` (replay).
- **Barre latérale** (`AppTopBar.kt`) : pilule quasi opaque (~95 %, liseré + ombre hors LITE), **sans badge compte** (plus d'avatar/initiale de profil : elle commence à la loupe Recherche,
  index 0 ; chaque écran passe `hasProfile = false` aux helpers `topBarMaxIndex/topBarSelectedIndex/topBarFocusedItem`, paramètre `profile` retiré d'`AppTopBar` ; changer de profil passe par les Réglages/la sélection de profil), affichée **uniquement quand elle a le focus**, dans toutes
  les sections sauf l'Accueil (`showCompactRail = true` : rail d'icônes seules sans focus, libellés quand Gauche lui donne le focus ; Droite/OK la replie), dessinée après le contenu de chaque écran pour rester au premier plan. Valider une section dans la pilule (Accueil, TV, Films,
  Séries, Sports, Recherche, Réglages) la masque et met le focus sur le 1er élément du contenu, comme Réglages : Accueil → rangées (`isSidebarFocused = false`),
  TV → chaînes (`enterChannels` : chaîne mémorisée, en cours ou 1re ; catégories si la liste est vide, puis les chaînes dès qu'elle arrive ; jamais « Outils EPG »), Recherche → barre de recherche, Films/Séries → 1re affiche. Une entrée dans une section avec un état restauré
  encore sur la pilule (`restoreState`) ramène aussi le focus au contenu (`LaunchedEffect(Unit)` dans Home/LiveTv/Search). Gauche au bord / Retour la réaffichent.
  Le contenu Accueil/TV commence encore à `SideNavContentStartPadding` (104 dp) ; Recherche/Films/Séries n'ont plus cette réserve : marges symétriques 28 dp (20 dp en hauteur compacte).
- **Abonnement IPTV sur l'Accueil** (`AppTopBar.SubscriptionLine`, paramètre `subscription`, Accueil seulement) : ligne 12 sp sous l'heure/la date en haut à droite.
  Source : infos de compte Xtream **déjà stockées** (`IptvRepository.observeHomeSubscription` = playlists actives Xtream + `observeAccountInfo`, empreinte vérifiée ;
  aucune requête à l'ouverture), `user_info.exp_date` en **secondes** (`parseXtream`). `IptvAccountInfoParser.homeSubscription` : null/0 → « Abo. illimité »,
  rien de stocké / pas de compte Xtream / sans réponse → ligne masquée, ≤ 7 j (`HOME_WARNING_DAYS`) → orange, expiré → rouge « Abo. expiré le … » ; plusieurs
  comptes : celui à traiter d'abord. Date `homeSubscriptionDate` (« 12 avr. 2027 »). Test : `IptvAccountInfoParserTest`.
- **Démarrage sur Accueil** (`MainActivity`, `LaunchedEffect(Unit)` près de `partnerRetry`) : une pile restaurée (redémarrage du processus) sur une autre
  section est ramenée à Accueil (hors Login/ProfileSelection/RemoteSetup) ; les liens lanceur/partenaire naviguent ensuite par-dessus.
- **Catalogues sans carrousel** : le billboard Netflix (Top 10 en carrousel) et le réglage « Netflix style » sont supprimés
  (préférence `netflix_home_style`, état Settings/Home, synchro cloud, migration ; une clé `netflixHomeStyle` envoyée par un serveur partenaire est ignorée).
  `NetflixHome.kt` ne sert plus qu'aux pages de service (`ServiceHomeScreen`). Pas de résumé sous les miniatures de l'Accueil. Ni rangée Historique ni Watchlist (`continue_watching`/`HOME_WATCHLIST_ROW_ID` filtrées dans `displayCategories` ; progression toujours enregistrée) ; « Nouveautés Films » (`IPTV_VOD_MOVIES_ROW_ID`) toujours en 1re position (`displayCategories`) ; les rangées VOD sont relues au démarrage depuis `cacheDir/home_iptv_vod_rows_<profil>.json` (écrit à chaque chargement réussi) pour être là dès la 1re image, avant le chargement réseau différé de 3 s.
  Accueil TV avant toute touche (`!userHasNavigated`) : le Hero = l'affiche sélectionnée (jamais un héros en cache/semé en fond ; logo/résumé VM seulement s'ils
  décrivent ce titre) ; « Nouveautés Films » arrivée après coup reprend la sélection (comparaison par id + `scrollResetRequest`) ; le défilement des rangées applique toujours un `scrollResetRequest` en attente (`resetPending`, sinon la rangée insérée en tête restait au-dessus de l'écran) ; avant toute touche, `displayHeroItem` est calculé directement depuis `displayCategories` (1er titre de `preferredHomeStartRowIndex`), sans attendre l'effet de focus. Retour à l'Accueil depuis une autre
  section (`navigateHome` → `SideNavigation.pendingHomeReset`) : `returnToStart` (1re rangée, 1er titre, défilement en haut) puis état « pas encore navigué ».
  L'Accueil TV utilise le Hero classique (`HomeHeroLayer`/`HeroSection`) qui suit l'affiche focalisée : fond, titre, année/durée/note, synopsis 2-3 lignes ;
  il est dessiné sous les rangées et la barre ; en LITE, pas d'image de fond plein écran (Accueil et Films/Séries), seulement le dégradé. Rangées TV à 92 % (`HOME_TV_ROW_SCALE`). Scrims Hero (Brush simples, sans flou) : noir quasi opaque à gauche (~70 % de la largeur) **derrière le titre/synopsis seulement** (effacé en `BlendMode.DstOut` de 46 à 60 % de la hauteur), plus de scrim bas : fond 100 % transparent derrière les rangées de vignettes (l'image du Hero reste visible) ; `BrowseHeroBackdrop` (Films/Séries) inchangé.
  Bande-annonce miniature (carte focalisée et Hero) : **son activé par défaut** (`trailer_sound_enabled` absent = `TRAILER_SOUND_DEFAULT` (vrai, util/HomePresentationMigration.kt, seule valeur par défaut lue partout), Réglages > « Son des bandes-annonces » pour couper ; un choix « Off » déjà enregistré reste respecté) ; le lecteur du `TrailerPlaybackPool` prend le focus audio (`setAudioAttributes(USAGE_MEDIA, true)`). Titre de secours : `heightIn(min)` + `lineHeight` explicite (pas de rognage). Films/Séries : Hero `BrowseHero` = toujours la vignette focalisée (titre/note immédiats, `heroItem = focusedRowItem`) ; seuls l'image de fond et les détails TMDB attendent `HERO_DEBOUNCE_MS` (`restingHeroItem`), et le fond n'affiche jamais l'image d'un autre titre (dégradé seul en attendant).
  **Rangées TMDB strictement VOD** (`SearchViewModel.buildRow` → `isInProviderVod` → `IptvRepository.hasVodMatch`) : Tendances, Populaires cette année,
  Mieux notés, Pépites, Derniers épisodes ne gardent que les titres du catalogue VOD chargé (3 pages TMDB max pour remplir 20 cartes ; sans VOD, rangée absente).
  Correspondance TMDB ↔ VOD stricte (`strictMovieTitleMatch`) : ID TMDB/IMDb, sinon clé de titre canonique **exacte** + année ±1 si connue, jamais une
  entrée portant un autre ID TMDB ; plus de score flou pour les films (index Xtream `findMovieCandidatesIndexed` et Stalker `matchStalkerVodItems`,
  le flou reste pour les séries) : « Avengers: Doomsday » ≠ « Avengers », pas de film approximatif lancé. Cache des sources `iptv_movie_source_cache_v2`
  (v1 pouvait garder des correspondances floues). Test : `IptvRepositoryStalkerVodTest`.
  Plus de rangée TMDB « New Releases / Nouvelles sorties » (ni chaîne `search_row_new_releases`, ni catalogue `new_releases`) : les nouveautés sont la rangée fournisseur « Nouveautés » (`IPTV_NEW_ROW_TITLE`), **toujours rangée 0**, puis rangée 1 fixe : Films = Trending, Séries = « Derniers épisodes » (`LATEST_EPISODES_ROW_TITLE`, TMDB `air_date` des 14 derniers jours) ; puis Popular This Year, Top Rated, Hidden Gems. Ces deux rangées sont épinglées dans `browseCategories` (la disposition enregistrée ne réordonne que les suivantes, Monter/Descendre sur elles est sans effet ; Masquer reste respecté) ; Historique ou une catégorie fournisseur ouverte passent encore devant.
- **Sports** : onglet dédié (`SideNavigation.pendingSports` → `SPORTS_GUIDE_CATEGORY`) ; TV et Sports partagent la route `tv` (état restauré, `sportsSelected` saveable) : `navigateTopLevel(tv)` pose `SideNavigation.pendingTvGuide` (hors Sports), que `LiveTvScreen` consomme pour quitter une vue Sports restaurée vers les catégories, pas d'entrée « Sports » dans la barre de catégories TV.
  `LiveNowSection.Sport` reste un classificateur caché (évite que le sport tombe en Divertissement).
- **Sections dynamiques** (`LiveNowSections.kt`, `live:*`) : scan EPG « Maintenant » sur chaînes FHD/4K, rendu dans la grille Arvio standard
  (`EpgGrid`), sans « Suivant » ni fanart. Les talk-shows/débats vont en Divertissement (`TALK_SHOW`).
  **Désactivées par défaut** : préférence profil `iptv_live_now_enabled` (`IptvRepository.observeLiveNowEnabled/setLiveNowEnabled`), bascule « Catégories dynamiques EPG » + sous-titre dans `CategorySidebar` (avant le tri auto). Off → `hiddenLiveNowSections` = toutes les sections : aucun scan, rien listé ; lue en `Boolean?` (une catégorie `live:*` restaurée n'est ramenée à « all » qu'une fois la préférence lue).
- **Hero** (`MiniPlayer.kt`, `GuideProgrammeSummary` + `ProgrammePoster`) : affiche EPG → `CardArtworkLookup` (respecte le palier) → logo chaîne ;
  titre, horaire, progression, résumé de 3 lignes max masqué si vide. Ni casting ni budget.
  Le cache disque now/next (`compactForCache`) garde la description du seul programme « now » pour que le résumé s'affiche dès le redémarrage.
- **Grille EPG (style TiviMate)** : logo, nom de chaîne et titre du programme centrés sur le même axe, même police (`CellTitle` 11 sp W500, 1 ligne,
  ellipse) ; ni heure début/fin ni durée dans les cases (`ProgramCell`, `ChannelProgrammeCanvas`), ni marquee ni barre de progression dans `ChannelRow`
  (la progression reste dans la case en cours) ; sans EPG : « … » si le guide peut encore arriver, sinon case vide. Pas d'animation d'alpha par case.
  Plage visible remontée par `sample` (pas `debounce`) : touche Bas maintenue → la fenêtre guide (−36/+72 chaînes, `onGuideVisibleRange`) et le cache
  `retainGuideWindows` (1000 chaînes) suivent pendant le défilement.
- **Plein écran, flèche gauche** : `LiveSidePanel` s'ouvre avec chaînes + replay de la chaîne active (replay mis à jour après 150 ms de pause sur Haut/Bas,
  Droite = entrer dans les programmes). Chaque ligne de chaîne montre le programme en cours + sa barre de progression (`nowNextMap`), y compris quand la colonne
  du programme du jour est ouverte à droite (`compact` : ligne de 54 dp au lieu de 58, le programme n'est plus masqué).
- **Replay ±60 s / Historique TV** (`LiveTvScreen`) : en replay, overlay non engagé, Gauche/Droite = `nudgeCatchup` ±60 s (borné 0..durée dispo) ; appuis rapprochés ou maintenus (flèches et boutons Recul/Avance) = cible cumulée (`catchupNudgeTargetMs`, aperçu `FullscreenHud.seekPreviewMs`) puis un seul seek 600 ms après le dernier appui (`CatchupNudgeSettleMs`, annulé si on a quitté le replay) ; lecteur en erreur → le seek rouvre le replay à la cible au lieu d'un `seekTo` ; replay en échec (`replayFailed()`) : Retour revient au direct même HUD ouvert ; en direct Gauche ouvre toujours le `LiveSidePanel`. Les boutons Recul/Avance du HUD passent aussi par `nudgeCatchup` en replay (10 s en direct, inchangé), la barre de progression focalisée avance de 60 s en replay ; libellé « +1 min / -1 min » (`seekPreviewDeltaMs`, cumul des appuis, 1,2 s). Replay continu (même chaîne) : `nextCatchupProgram` (CatchupSeekTarget.kt, guide `effectiveGuideNowNext` + `canReplay`) ; `>|` en replay = programme suivant (grisé sans suivant, `HudIconButton(enabled)`), en direct = chaîne suivante ; fin du programme (`STATE_ENDED` ou flux qui dépasse la fin) et saut au-delà de la fin (`seekCatchupBy`, `nudgeCatchup` non borné s'il y a un suivant) → `continueCatchupWithNext(dépassement)` : rechargement de l'URL du programme suivant à l'offset. **`LiveTvScreen` est à la limite JVM de 64 Ko par méthode** (63,7 Ko avant cet ajout ; « Method too large ») : toute nouvelle logique va dans un composable à part (`rememberNextCatchup`, `CatchupEndWatcher`), et ne pas ajouter de capture aux fonctions locales très appelées (`prepareStream`, `seekCatchupBy`). Test : `CatchupPlaybackControlsTest`.
  Lecteur Films/Séries (`PlayerScreen`) : D-pad (contrôles masqués), touches média, boutons et barre de progression = `PLAYER_SEEK_STEP_MS` (60 s, plus d'accélération) ; un appui isolé seek tout de suite (`SeekInteraction.step` : `QuickSkip`), un appui répété dans les 2,2 s passe en aperçu (`Browsing`) ; l'overlay affiche « ±N min ». Overlay engagé (OK) : Haut/Bas ne zappent plus (navigation entre rangées), rangée `HudRecentRow` (Historique, chaînes récentes, Effacer) sous les contrôles. `TvHistoryRepository` (DataStore dédié `tv_history`, par profil, 100 entrées, clé chaîne + début du programme, `IptvChannel` complet stocké) alimenté après 10 s de lecture puis toutes les 30 s (+ à la sortie) ; `TvHistoryPanel` (liste par jour + détail) ; OK = `resumeTvHistory` (direct, ou replay à `positionMs`). Test : `TvHistoryTest`.
- **Triple Retour** (`MainActivity.dispatchKeyEvent`) : 3 appuis Retour à ≤ 800 ms d'intervalle (`TRIPLE_BACK_WINDOW_MS`) → `finishAffinity()`, sur tout écran.
- **Retour long** (`LiveTvScreen.kt`, `BackHoldState`, `BackLongPressMs` = 500 ms) : minuteur coroutine sur l'appui ; à 500 ms → `resumeLiveFullscreen()`
  (chaîne en cours ou dernière vue). Appui court → `onBackPressedDispatcher.onBackPressed()` au relâchement. Jamais de réinjection de KeyEvent.
- **Fallback EPG free-epg.de** (`data/repository/FreeEpgFallback.kt` + `IptvRepository.fillMissingGuideFromFreeEpg`, déclenché par
  `TvViewModel.scheduleFreeEpgFallback` 60 s après la synchro, jamais pendant un backfill) : seulement les chaînes sans programme aujourd'hui
  avec préfixe pays ; correspondance stricte des noms normalisés ; flux `https://free-epg.de/api/epg/{cc}.xml.gz` en streaming ;
  écrit dans `IptvEpgIndex` ; TTL 6 h par pays ; budget par palier (LITE 200 chaînes/1 pays, BALANCED 800/2, FULL 3000/3).

- **Cache EPG / Sports** : les parseurs XMLTV (pull, SAX, free-epg) ignorent en streaming les programmes hors fenêtre avant de lire titre/desc.
  `fetchAndParseEpg` ne retélécharge pas un flux parsé il y a moins de `XMLTV_FEED_TTL_MS` (3 h, clés `_parsed_at`/`_parsed_key`) : il lève
  `EpgNotModifiedException` (traité comme un 304) ; un rechargement forcé passe `allowFreshSkip = false`.
  Scan Sports EPG : **plus lancé** (l'écran Sports vient de l'API oTVo) ; `IptvRepository.cachedSportsChannelIds`, `SportsEventIndex`, `buildSportsCatalogue`… restent, couverts par leurs tests, sans appel en production.

- **Pas de VOD dans la TV (critique)** : `get.php?type=m3u_plus` liste aussi films/séries (~380k entrées `/movie/`, `/series/` .mkv).
  `isVodPlaylistEntry` (IptvRepository) les écarte dans `parseM3u` et des caches legacy ; `IptvChannelStore.purgeVodStoreOnce` supprime une fois le fichier de base (jamais de DELETE massif dans `onUpgrade` : verrou tenu → ANR du fil UI).
  La VOD passe uniquement par les catalogues Xtream, jamais par la liste de chaînes ni l'index du guide.
- **IDs Xtream stables (critique)** : si `get_live_streams` échoue et qu'on retombe sur le M3U, les chaînes gardent l'ID `xtream:<streamId>`
  (`fetchChannelsForPlaylistWithRetries`). Sinon l'index EPG (clé `xtream:<id>`) ne correspond plus et les sections dynamiques
  (Divertissement, Cinéma…) disparaissent faute de programme « Maintenant ».
- **Sports = vue dédiée sur TV** : `sportsStandalone` (Sports choisi hors tactile) masque le tiroir de catégories et le Hero ; Gauche depuis
  la 1re carte et Retour mènent à la barre latérale ; TV dans la barre rouvre les catégories. Données : événements de l'API oTVo seulement
  (voir « API Sports oTVo »), chaînes IPTV pour la diffusion, sources d'add-ons sports rattachées. Mobile : même source.
- **Sports, sélection au premier accès** : `SportsHiddenPrefs.sportsOnboardingCompleted` (SharedPreferences `arvio_sports_prefs`, faux par défaut) :
  à la toute 1re ouverture de Sports (`rowBuilder == null`), `SportsHideDialog` (cases à cocher) s'ouvre seul ; fermer/valider passe le drapeau à vrai,
  ensuite seul le bouton Filtres l'ouvre. Les sports décochés sont retirés des événements avant la construction des rangées : aucune carte, aucune requête.
- **Calendrier sportif limité** (`data/repository/SportsSelection.kt`) : seuls les sports cochés et la fenêtre J-1..J+7.
  Flux ARVIO (`SportsMetadataRepository`) et ESPN (`EspnScoreboardSource`) : **plus appelés** par l'écran Sports (`SportsRepository.loadMetadata` = API oTVo seule) ; classes gardées, règles ci-dessous inchangées si on les rebranche.
  ESPN (`EspnScoreboardSource`) : cache par ligue (`leagueCache`), ligues des sports décochés jamais interrogées et retirées du cache ; cocher un sport
  ne charge que ses ligues ; tous paliers hors LITE : par sport coché, ses championnats choisis (`selected_leagues`, clés `SPORT|nom`), sinon toutes ses ligues
  (un choix Football ne masque jamais le Rugby) ; F1 (`racing/f1`) incluse, un événement sans domicile/extérieur garde son nom (« Abu Dhabi Grand Prix »).
  Championnats sans tableau ESPN (MotoGP, ATP/WTA, EuroLeague ; Challenge Cup absente : ID TheSportsDB introuvable, 4549 = Coupe du monde FIBA) : `SportsDbArtwork.LEAGUES` (IDs TheSportsDB) → `eventsnextleague`/`eventspastleague`
  (`leagueEvents`, + `eventsround.php` des journées du prochain/dernier match (9-12 matchs, 2 appels max ; `eventsseason` plafonné à 15 depuis le début de saison,
  `eventsday` à 3/jour : inutiles), disque `otvo_sportsdb_feeds` 6 h en forme compacte `encodeEvents` (clés `v2:`), 80 flux / 200k caractères / 48 h max (`storeFeed`),
  ancien flux gardé en cas d'échec/429 ; images dans le cache disque Coil borné par palier `imageDiskBytes`) → `sportsDbFixture` (id numérique). Flux ARVIO (`SportsMetadataRepository`, document unique) : JSON tronqué (`trimSportsMetadata`) avant écriture disque ;
  décocher purge mémoire + disque sans requête ; recocher force un nouveau téléchargement ; tout décoché = aucune requête. `SportsHiddenPrefs.changes`
  relance `metadataRequest` dans `LiveTvScreen` (600 ms d'attente). Test : `SportsSelectionTest`.
- **Rappels Sports** (`data/repository/SportsReminders.kt`, `ui/screens/tv/live/SportsReminderUi.kt`) : OK maintenu (répétition de touche) sur une carte
  à venir → `SportsReminderDialog` (#0D0F14 à 96 %, À l'heure / 5 / 15 / 30 min / 1 h / 2 h, Annuler si actif ; délais déjà passés masqués) ; le relâchement
  n'ouvre pas la fiche ; le dialogue ignore OK (répétitions + relâchement) jusqu'à un nouvel appui distinct (`armed`), focus sur le 1er délai. Stockage : SharedPreferences `otvo_sports_reminders` (rappels actifs seulement, purgés dès le début du match), une alarme
  `AlarmManager` par rappel (exacte si `canScheduleExactAlarms`, sinon `setAndAllowWhileIdle`) → `SportsReminderReceiver` (pas de service) ;
  `rescheduleAll` au démarrage de `MainActivity` (IO) **et** par `SportsReminderBootReceiver` (`BOOT_COMPLETED` + `MY_PACKAGE_REPLACED`, permission `RECEIVE_BOOT_COMPLETED` : les alarmes ne survivent ni au redémarrage ni à une mise à jour). Au déclenchement : app visible (`appVisible`, onStart/onStop) → `SportsReminderOsd`
  (Popup focalisable en haut à droite, Regarder/Ignorer, 15 s) ; sinon notification (extra `EXTRA_CHANNEL`). Regarder → `playRequest` →
  `AppNavigation` ouvre `Screen.Tv.createPlayRoute` (jamais en profil Enfants). Cloche `ReminderBell` sur la carte et le Hero. Test : `SportsRemindersTest`.
- **Rappels sur toute la grille TV** : même stockage que les rappels Sports (`SportsReminders`, format `v2\t` : début, délai, id chaîne, nom chaîne,
  source `sports`/`epg`, titre ; l'ancien format à 4 champs reste lu). OK (ou tap) sur un programme **à venir** de la grille (`EpgInteractionAction.Remind`,
  `epgProgramActionTarget` ; jamais sur un « … ») ou du guide plein écran → `EpgReminderDialog` (même dialogue, « Au début du programme »), id
  `SportsReminders.epgId(channelId, début)` ; le focus reste sur la case (pas de sortie de l'EPG). Cloche (`NotificationsActive`) devant le titre :
  `ProgramCell(hasReminder)` et `ChannelProgrammeCanvas` (dessinée), ids collectés une fois dans `EpgGrid`. Notification/OSD : nom de chaîne + heure ;
  Regarder ouvre `channelId` (`playRequest`). Purge des rappels commencés à chaque lecture (`load`). Tests : `SportsRemindersTest`, `EpgProgramActionsTest`, `EpgGridActionTest`.
- **Recherche floue** (`util/FuzzySearch.kt`) : clé normalisée = `FreeEpgFallback.normalize` (minuscules, sans accents, sans préfixe pays `|FR|`, sans
  qualité FHD/HD/4K, « + » → plus). `score` : exact > préfixe > début de mot > sous-chaîne > chaque mot de la requête trouvé exact/préfixe/à 1 faute
  (5-7 lettres) ou 2 (≥ 8), aucune sous 5 lettres, 1re lettre jamais modifiée (« dune » ≠ « une ») (distance OSA bornée : inversion comprise, aussi sur le début d'un mot inachevé) > pliage phonétique français (`fold` : ph→f, qu→k…,
  seulement si les mots commencent par le même son, mot plié ≥ 4 lettres, égalité ou préfixe sans faute en plus : dun ≠ duk ≠ dan) ; mots < 3 lettres et nombres jamais approximés (tf1 ≠ tf2). `rank` trie par score puis ordre du catalogue.
  Index en mémoire : chaînes (`IptvRepository.channelSearchIndex`, noms du `IptvChannelStore` visités une fois par liste, reconstruit en tâche de fond à
  chaque `invalidatePagedChannelStoreCount`, qui incrémente `channelStoreVersion` : un index lu pendant une réécriture sert la recherche en cours sans être gardé ;
  `channelListVersion()` = clé liste + version, pour les autres index locaux) → `pagedSearchChannels` (overlay de recherche TV, ligne Chaînes de la recherche globale ; repli SQL LIKE si échec) ;
  VOD fournisseur (`vodTitleKeys`, clés gardées tant que la même liste Xtream en mémoire est servie, calculées une fois dans `iptvCacheScope` via `util/SourceTaskCache` : une frappe annule l'attente, jamais
  ce calcul ; un calcul en échec n'est jamais gardé, l'appel suivant le relance — test `SourceTaskCacheTest`) dans `getDelegatedVodCatalogSeeds(titleQuery)` ; `FuzzySearch.rank(checkCancelled = { ensureActive() })` vérifie l'annulation toutes les 1024 clés : chaque nouvelle frappe
  (`cancelLocalSearch` / `startLocalSearch`) arrête aussitôt le tri du catalogue précédent.
  `SearchViewModel` : recherche locale (chaînes, replays, VOD, Sports) lancée après `LOCAL_SEARCH_DEBOUNCE_MS` (120 ms) sur `Dispatchers.Default`
  (`startLocalSearch`, une fois par requête/portée), TMDB garde le debounce du palier ; `searchIptvVod(onProviderTitles)` publie d'abord les cartes
  fournisseur puis les fiches TMDB. Rangée **Sports** (`SEARCH_SPORTS_ROW_ID`, hors portée Films/Séries) : copie en cache de l'API oTVo (`cachedMetadata`,
  aucune requête), matchs non terminés, titre + compétition (classement flou), carte = 1er diffuseur trouvé dans la liste (sinon écartée) avec l'association
  **stricte** de l'écran Sports (`sportsSearchChannel` : `sportsBroadcasterKeys` ↔ `SportsBroadcasterIndex`, groupes masqués et chaînes adultes exclus, index gardé
  tant que `channelListVersion()` et les groupes masqués ne changent pas ; jamais la recherche floue des chaînes) — test `SportsSearchChannelTest`. Les programmes EPG (replay,
  « maintenant ») restent une recherche SQL par sous-chaîne. Test : `FuzzySearchTest`.
- **Illustrations Sports (TheSportsDB, clé gratuite `123`)** : `SportsDbArtwork.kt` (seul client d'illustration sport ; `CardArtworkLookup` ne sert plus
  qu'aux sections dynamiques Anime/autres). Libellé nettoyé (`cleanQuery` : tags pays/qualité, horaires, préfixe compétition ; `splitTeams` sur vs/-/ / /@,
  « A @ B » inversé) → `searchevents.php` (strThumb/strFanart + badges) puis `searchteams.php` par équipe ; sans deux équipes (`competitionArt`) : préfixe sport retiré (« Rugby : »),
  `searchevents`, puis `lookupleague.php?id=idLeague` (strFanart1/strBanner/strPoster/strBadge), `strLeagueBadge`, puis `search_all_leagues.php?s=<sport>` (nom/alternatif ;
  `searchleagues.php` n'existe pas en v1, clé gratuite = 5 ligues par sport). Titre générique d'une ligue connue (`leagueFor`, jamais d'un autre sport) :
  `find(title, startMs, hint)` → match unique de la ligue à ±2 h du créneau (`slotArt` : strThumb ou deux logos), sinon `lookupleague` (fanart/bannière, ou badge
  `logo = true` affiché en `Fit` dans la carte et le Hero TV). Cache mémoire + disque (`otvo_sportsdb_artwork`,
  7 j trouvé / 24 h rien), une requête partagée par clé, permis = `artworkConcurrency` par appel HTTP, pause 60 s après un 429, jamais en LITE.
  Rendu `EventArtwork` (cartes, Hero `SportsFocusPreview`, dialogue) : 1) image plein cadre `Crop`, 2) badges face à face + « VS »,
  3) dégradé sombre + icône du sport (seul cas avec compétition/titre superposés, `overlay` ; sinon titre et compétition restent sous la carte) ; jamais de logo de chaîne. Hero TV (`MiniPlayer`) : chaîne Sports → `SportsDbArtwork`. Test : `SportsDbArtworkTest`.

- **API Sports oTVo** (`data/repository/OtvoSportApi.kt`, `https://otvo-sport-api.onrender.com/api/matchs`) : programmes sport des chaînes françaises,
  **seule source** des événements de l'écran Sports (`SportsRepository.loadMetadata()`/`cachedMetadata()`) : jamais l'EPG XMLTV, ni flux ARVIO ni ESPN.
  `buildApiSportsCatalogue` (SportsCatalogue.kt) : une carte par `fixture` `otvo:` (heure exacte de l'API, programme de 3 h = fenêtre « en direct »), chaque
  diffuseur de l'API apparié à la liste IPTV par nom normalisé (`sportsBroadcasterKeys`/`sportsChannelKey` : « Canal+ » ↔ « |FR| CANAL+ FHD », « Canal+ Live 1 » ↔
  « |FR| CANAL+ LIVE 1 HD » ; index `SportsBroadcasterIndex`, groupes exclus et adultes écartés) ; `SportsGuideEvent.apiEvent` reste visible sans aucune chaîne trouvée.
  Garde tout sauf `type == "emission"` (le serveur, projet `mon-api-sport`, retire déjà émissions, magazines et résumés) : directs, matchs, séances
  officielles sans chaîne (`non_confirme`, F1/MotoGP) **et rediffusions** (beaucoup de sports n'existent qu'en différé : jiu-jitsu, biathlon…), jamais `live` ; passage affiché de type `rediffusion` → `SportsFixture.replay` (faux si un direct partage l'horaire) →
  `SportsGuideEvent.isReplay` : badge « REDIFFUSION » (`live_sports_badge_replay`, fond bleu) **en bas à gauche** de la miniature de la carte, à l'antenne ou à venir ;
  à l'antenne, plus de badge en haut (réservé aux directs et aux horaires) ; carte sans image (`overlay`) : légende remontée de 18 dp. Test : `OtvoSportApiTest` ;
  libellés français hors liste `SPORTS` (`sportLabel`) → « Other sports » ; sports de combat (ju jitsu, arts martiaux, grappling) → UFC / MMA ; « Tennis de table » ≠ Tennis.
  La collecte doit couvrir J..J+7 (`collecter(nb_jours=8)`) : une collecte ancienne à 4 jours faisait disparaître Top 14 et autres compétitions du week-end ; heures `date`+`heure_debut` en Europe/Paris ; une entrée par
  match et horaire, chaînes (`chaines` + `chaine_tv`) fusionnées en `SportsBroadcaster(pays France)` → appariées aux chaînes IPTV comme le flux ARVIO.
  Statut : `live` si direct et commencé depuis < 3 h (`LIVE_MS`, l'API n'a pas d'heure de fin), `finished` après 3 h, sinon `scheduled`.
  `thumb_url` = image de la carte, `logos.domicile/exterieur` = badges face à face ; libellés français mappés vers `GuideSport` (`sportLabel` : Foot, Basket…).
  OkHttp `callTimeout` 15 s (hébergeur en veille), rafraîchi toutes les 10 min (60 s après un échec), copie disque `cacheDir/otvo_sport_matchs.json`
  = **sports cochés seulement**, chaque événement gardé jusqu'à sa fin estimée + 1 h (`retained` : dernier passage + `LIVE_MS` + `KEEP_AFTER_END_MS`),
  purge à chaque lecture/écriture, plus d'âge global de 24 h ; un échec réseau garde la copie. `otvo_sport_matchs.etag` = ETag puis (2e ligne)
  les sports absents de la copie : `If-None-Match` envoyé seulement si la copie couvre les sports cochés, recocher un sport absent force une
  requête sans ETag (`matchesHidden`) ; `304` = copie gardée, rien téléchargé ni analysé. `LiveTvScreen` affiche `cachedSportsMetadata()` dès
  l'ouverture, avant le snapshot IPTV et le scan réseau (qui met à jour ensuite). Test : `OtvoSportApiTest.diskCopyKeepsCheckedSportsUntilAnHourAfterTheEnd` ;
  rediffusions regroupées par le serveur (`diffusions`) : `toArtwork` montre le passage en cours (3 h), sinon le prochain, sinon le dernier
  (statut `live` seulement si ce passage est un direct, chaînes de ce seul passage) ; les autres passages à venir → `SportsFixture.airings`
  (affichage seul), ligne « Autres diffusions : … » sur la fiche (`live_sports_other_airings`, 6 max) ; sports décochés filtrés, tout décoché = aucune requête. Carte : badge = nom du 1er diffuseur oTVo (`fixture.id` `otvo:`),
  + « · N chaînes » trouvées dans la liste ; fiche : « Diffusé sur : … » (tous les diffuseurs de l'API), puis les seules chaînes de la liste, ou
  « Aucune de ces chaînes n'est dans votre liste IPTV ». Visuel : `thumb_url`, puis logos domicile/extérieur ; image non paysage (logo de compétition) en `Fit`.
  Échec de l'API (liste vide) → `sportsError`, rouvrir Sports relance la requête (`sportsRefresh`).
  État vide / erreur (« Programme indisponible »…) : Réessayer et Playlists sont de vrais boutons focalisables (`SportsStateAction`, pilule blanche au focus) ;
  focus initial sur Réessayer quand Sports demande le focus (`focusSignal`, comme la 1re carte, jamais volé à la pilule), Bas depuis l'en-tête y mène
  (`moveTo` sans rangée), et leur focus passe la zone TV à `SPORTS` (`onContentFocused`), sinon le gestionnaire de touches de `LiveTvScreen` pilotait encore la barre.
  Accueil en erreur (aucune rangée) : focus initial sur Réessayer. Test : `ApiSportsCatalogueTest`.
  `SportsGuidePane.moveTo` : une rangée hors limites (Bas sur la dernière) ne bouge pas ; seul l'état sans rangée renvoie à `firstFocus` (sinon retour à la 1re carte).
  Fenêtre des rangées : `sportsGuideRows` filtre par défaut sur `SportsDay.WEEK` (aujourd'hui + 6 jours, comme la vue calendrier) ; l'ancien `BOTH` (aujourd'hui/demain)
  vidait l'écran quand les sports cochés ne jouaient qu'à J+2.. (Pro D2) ; le message « Visuel de l'événement indisponible » ne compte que les sports/championnats affichés. Test : `SportsGuideTest.defaultRowsKeepMatchesLaterThisWeek`.
  Image de secours : `EventArtwork` affiche `sports_card_<sport>` (local) en placeholder Coil pendant le chargement. Test : `OtvoSportApiTest`.

- **Films / Séries (TV, `SearchScreen`)** : plus de menu d'onglets (Films / Séries TV / Anime / Recherche) ni dans l'UI ni dans le code
  (`BROWSE_TABS`, `browseBarIndex`, `searchOpen` supprimés) ; `BrowseBar` : icône Loupe puis Filtres à droite (Gauche/Droite entre les deux, `browseBarSearchFocused`).
  Loupe (Films/Séries) = recherche limitée au type (`browseSearchOpen`) : `SearchViewModel.setSearchScope` ⇒ TMDB `search/movie` ou `search/tv`, VOD fournisseur du seul type, ni chaînes, replays, personnes, recherche IA ni YouTube (rien n'est interrogé) ; sans add-on Stremio films/séries actif (`StreamRepository.hasVodStreamAddon`), aucune recherche (globale ou loupe) n'interroge TMDB ni les add-ons : VOD et chaînes/replays IPTV seulement (la VOD fournisseur reste rapprochée de TMDB pour ouvrir sa fiche) ;
  Retour depuis cette recherche la ferme (requête vidée) et rend le focus à la loupe. Recherche (TV, `backFromZone`) : Retour = résultats/filtres → champ de recherche → pilule (`focusSidebar`),
  jamais par l'icône Filtres de la barre (un panneau de filtre ouvert se ferme d'abord) ; les flèches y mènent toujours. Sinon la recherche globale reste la destination Recherche
  (`tvSearchMode` = type `ALL`, requête non vide ou `browseSearchOpen`). Paramètres reste dans la pilule, heure/date en haut à droite.
  Gauche depuis l'élément le plus à gauche (1re carte d'une rangée, icône Filtres, 1er filtre/recherche récente) → `FocusZone.CATEGORIES` :
  `BrowseCategoryPanel` liste d'abord les rangées existantes (Nouveautés, Trending…), puis les catégories VOD (Films) ou séries
  (Séries) du fournisseur IPTV (`SearchUiState.iptvCategories`, libellés d'origine, ordre du fournisseur tant que l'utilisateur ne les déplace pas — voir « Organiser les catégories ») ;
  Haut/Bas choisit, Droite ouvre la rangée tout de suite, OK l'ouvre **au relâchement** (OK maintenu ou Menu = menu d'actions), Gauche → pilule (panneau fermé, pilule déployée avec libellés ; pas de rail replié dans Films/Séries), Retour → contenu. Depuis la pilule, Droite (remappée en Bas par `MainActivity`) la replie et rend le focus à la grille (`sidebarBackToGrid`, jamais au panneau) ; Retour sur la pilule mène toujours à l'Accueil, et Retour depuis une affiche va droit à la pilule (`filmsOrSeries`, sans passer par Loupe/Filtres) ; en Recherche/loupe, comportement inchangé. Une catégorie fournisseur se charge à la sélection seulement (`openIptvCategory`, 60 titres,
  filtre exact par `categoryId` dans `getDelegatedVodCatalogSeeds`) et devient la 1re rangée ; le focus y passe une fois chargée (vide → le panneau reste). Indisponible en grille filtrée et en Recherche (Gauche → pilule directement).
  Le panneau est collé au bord gauche (`start = 0`), pleine hauteur (marge verticale 10 dp), coins arrondis à droite seulement (20 dp), fond quasi opaque `#0A0A0D` à 97 %, liseré fin sur le seul bord droit, ombre hors LITE ; ouverture instantanée, défilement sans animation en LITE.
  **Organiser les catégories** : dans ce panneau, OK court (au relâchement) ou Droite ouvre l'entrée ; OK maintenu (répétition de touche) ou Menu ouvre
  le menu d'actions de l'entrée (`BrowseActionsMenu`, partagé avec la rangée Historique, titre = nom de la catégorie, à droite du panneau) : Monter / Descendre (dans son groupe :
  rangées Nouveautés/TMDB d'un côté, catégories fournisseur de l'autre ; le focus suit l'entrée), Masquer (la rangée disparaît aussi de la grille ; jamais la
  dernière rangée, sinon le panneau ne s'ouvrirait plus, ni la catégorie fournisseur ouverte à l'écran `openedProviderKey`), « Réafficher les catégories masquées (N) », Annuler ; Retour/Menu ferme. Historique reste 1er et fixe.
  Stockage `BrowseCategoryLayout` (ordre + masquées, clés = id de rangée ou `iptvcat:<id>`) dans SharedPreferences `otvo_browse_category_layout`, par
  profil **et** par type (Films ≠ Séries) ; une entrée jamais déplacée garde sa place après celles déplacées. Appliqué dans `browseCategories` et
  `providerCategories`, donc panneau, grille et index de focus restent cohérents. Test : `BrowseCategoryLayoutTest`.

- **Grille Films / Séries (TV)** : `RowsLayer(gridColumns = BROWSE_GRID_COLUMNS)` (8) quand `browseGridMode` (= `categoriesAvailable`) : chaque catégorie
  devient une grille de 8 affiches par ligne sur toute la largeur (largeur calculée depuis `maxWidth`), une entrée `LazyColumn` par ligne (titre sur la ligne 0).
  Gauche ne passe jamais à la ligne précédente (1re colonne → panneau Catégories) ; Droite sur la dernière affiche d'une ligne → 1re de la ligne suivante
  (catégorie suivante après la dernière ; idem grille filtrée) ; Haut/Bas (`moveBrowseGridLine`) ±8, puis catégorie
  voisine sur la même colonne ; Haut depuis la 1re ligne de la 1re catégorie → Filtres/barre. Images : lignes paresseuses, Coil à la taille de la carte,
  pas de logo superposé en LITE. La Recherche garde ses rangées horizontales.
- **Entrée Films / Séries (TV)** : comme Réglages, ouvrir Films ou Séries (pilule ou `SideNavigation.pendingDiscoverType`) masque la pilule et met le focus
  sur la 1re affiche de la 1re rangée (`FocusZone.RESULTS`, jamais l'icône Filtres) ; tant que les rangées chargent, la barre garde le focus natif.
  `RowsLayer` est recréé par type (`key(query, selectedType)`, focus redemandé) et le Hero n'attend pas `HERO_DEBOUNCE_MS` au 1er titre d'un type.
  Gauche depuis le bord → panneau Catégories, Gauche encore → pilule (inchangé).
- **Filtres Films / Séries** (`DiscoverFilterSpecs.discoverChips`) : plus de puces Année (décennie/année) ni Langue ; `DiscoverFilterId` sans `YEAR`/`LANGUAGE`.
  L'état `decade`/`year`/`language` du `SearchViewModel` reste (jamais défini depuis l'UI). Libellés traduits via `values-fr`.
- **Langue OS** : sans choix explicite (`profile_*_content_language` / `last_app_language`), l'app suit la langue système (`defaultAppLanguage`) :
  toute langue de `TMDB_LANGUAGES` (déplacée dans util/AppLanguage.kt ; codes hérités iw/in/nb/fil normalisés), sinon repli `en-US`.
  Audio par défaut : `MainActivity` appelle `followSystemAudioLanguage` à chaque profil actif : écrit `systemAudioLanguage()` (nom anglais de
  `AUDIO_LANGUAGE_OPTIONS`) dans `default_audio_language` et la même valeur dans le témoin `default_audio_language_auto` ; tant que les deux
  sont égaux (ou la clé absente) il suit l'OS, langue non proposée → clé retirée (« Auto (Original) »). Un choix manuel
  (`SettingsViewModel.setDefaultAudioLanguage`) retire le témoin et n'est plus jamais écrasé. Test : `AppLanguageTest`.
  Textes : jamais de littéral affiché en dur dans le Kotlin ; `strings.xml` + `values-fr` (complet), ou une entrée `tr()` → `R.string`
  (clés Bibliothèque `library_*`). Les données restent en anglais et sont localisées à l'affichage (`liveCategoryLabel`, titres de rangées par id).
- **Historique Films / Séries** : `ViewingHistoryRepository` (local, par profil, DataStore `viewing_history_v1`, 300 titres max, une entrée par film/série)
  alimenté par `PlayerViewModel.saveProgress` après 60 s de lecture (jamais live/sport) ; indépendant de Trakt/Simkl/cloud (retirer n'efface aucune marque « vu »).
  1re entrée du panneau Catégories (`historyEntries`, avant Nouveautés / catégories fournisseur) ; ouverte, elle devient la 1re rangée
  (`HISTORY_ROW_ID`, exclusive avec une catégorie fournisseur ; vide → « Historique · vide », le panneau reste).
  Rangée Historique : OK court (au relâchement) = ouvrir, ou cocher en mode sélection ; OK maintenu ou Menu = `BrowseActionsMenu`
  (Retirer / Sélectionner plusieurs, puis Retirer la sélection (N) / Tout sélectionner / Annuler) ; Retour annule la sélection.
- **Sports, Golf ≠ Rugby** : `GuideSport.GOLF` passe avant `RUGBY` (« champions cup » nomme aussi du golf) ; `sportsChannelSport(group, name)` donne
  la priorité au nom de la chaîne (« Golf Channel ») sur son groupe fournisseur. Test : `SportsGuideTest.golfIsNeverClassifiedAsRugby`.
- **Tri automatique TV** (`ui/screens/tv/live/LiveAutoSort.kt`, préférence profil `iptv_auto_sort` via `IptvRepository.observeAutoSort/setAutoSort`) :
  ligne bascule dans `CategorySidebar` (après les catégories du haut) : « Activer le tri automatique » / « Revenir au tri du fournisseur ».
  Actif → la section `global` de l'arbre est remplacée par les groupes `auto:*` et `playlistSections` est vide : les groupes du fournisseur
  sont masqués, jamais modifiés (désactiver les réaffiche). Favoris (`fav`), Récents, sections dynamiques `live:*` et l'onglet Sports restent inchangés.
  Périmètre : chaînes live seulement (store sans VOD + `isVodPlaylistEntry`), langue système uniquement (`Locale.getDefault()` → préfixe pays
  du groupe/nom, `autoSortLanguageCodes` ; sans préfixe = masqué), adultes/groupes masqués/verrouillés exclus. Ordre fixe : Généraliste (TNT, Canal+),
  Cinéma (sans séries), Séries & Divertissement, Découverte, Anime, Infos (talk-shows inclus), Sports (`auto:sports`, exception voulue à « pas
  d'entrée Sports »), Musique, Ultra HD / 4K+, Autres.
  Classement `classifyAutoSort`, priorité stricte : qualité 4K+ → **signal 1** règles explicites sur le nom nettoyé
  (`FreeEpgFallback.normalize` : sans préfixe pays/qualité, « + » → « plus ») puis le tvg-id (`classifyAutoSortExplicit`, listes de chaînes ;
  seul « Canal+ » exact est Généraliste, ses déclinaisons vont en Cinéma/Séries/Sports ; Téva, Paris Première, RTL9, AB1, TV5 Monde, Comédie+… = Généraliste)
  → **signal 2** mots-clés du groupe fournisseur d'origine puis de la `<category>` EPG du programme en cours (`classifyAutoSortText`)
  → **signal 3** catégorie iptv-org (`IptvOrgCatalog`, `channels.json` lu en streaming, pays de la langue seulement, cache disque
  `filesDir/iptv_org_*.json` TTL 7 j ; `refreshIptvOrgCategories` jamais en LITE, échec/hors ligne silencieux, sans relancer
  le tri figé ; le scan ne lit que le cache) → Autres. EPG et iptv-org ne sont consultés que pour les chaînes restées en Autres ; tout tourne sur IO.
  Panneau TV (`CategorySidebar`) : « Actualiser EPG » = pilule à liseré accent (`SidebarRow(outlined = true)`) ; avec « Toutes les chaînes » et la bascule
  « Catégories dynamiques EPG » (+ descriptif), elle est repliée derrière la ligne « Outils EPG » (flèche v/^, `epgToolsOpen`, fermée par défaut, OK déplie/replie),
  placée après Favoris/sections `live:*` et avant le tri auto ; repliée, cette ligne porte le focus de la catégorie cachée sélectionnée. Titre `EPG Dynamique` au-dessus de la 1re section `live:*` ;
  titre `Tri automatique` au-dessus de la bascule (`SidebarTitle` : gras souligné, texte simple non focalisable) ; plus d'en-tête de section « AUTO ».
  Doublons : clé `liveNowChannelKey`, une entrée par chaîne (FHD > HD > inconnu > SD), 4K+ jamais fusionnée ; Favoris fusionnés aussi
  (`AutoSortRows.representativeId` + `autoSortRepresentatives`). Lecture : après échec des relances live, `nextVariant` enchaîne FHD → HD → SD (jamais en replay).
  Mots-clés du titre élargis (Sports : DAZN, F1, MotoGP, Canal+ Live, Prime Video… ; Cinéma : action, thriller, drame… ; Découverte : Arte, RMC Story, géo…) ;
  exceptions exactes `GENERAL_EXACT` (Canal+, Comédie+ = Généraliste), TF1 Séries Films / Série Club = Séries. Le préfixe pays (`|FR|`, `[FR]`, `FR:`) sert au filtre de langue
  (`countryFromPrefix`, mémorisé par groupe) et est retiré avant le classement et dans `liveNowChannelKey`. `loadAutoSortRows` tourne sur `Dispatchers.Default`
  (lectures SQLite / cache iptv-org en `withContext(IO)`), classe une seule fois (`classifyAutoSortFirst`, puis `classifyAutoSortLater` pour les seules chaînes en attente)
  et mémorise `classifyAutoSortText(group)` par groupe.
  Scan unique (Default, `visitStoredChannelLabels` + chaînes en mémoire) à l'activation ou au changement de ses entrées. Test : `LiveAutoSortTest`.
  `AutoSortRows` ne garde que des **ids** par groupe (+ chaînes déjà en mémoire) : le groupe ouvert est lu dans le store à la sélection
  (`loadAutoSortChannels`), jamais toute la langue. Résultat gardé dans `TvViewModel.cachedAutoSortRows` (comme `cachedLiveNowRows`) **et figé
  sur disque** (`AutoSortFrozen`, `filesDir/auto_sort_<hash périmètre>.json` : ids + variantes, jamais de chaînes ni d'EPG ; `withMemory` redonne
  ensuite les chaînes en mémoire des petites listes) : relu tel quel au lancement / à l'ouverture de la TV. Recalcul **uniquement** sans fichier figé,
  sur « Actualiser EPG » (`TvViewModel.refreshEpgNow` → `autoSortRecomputeRequest`) ou si la playlist/les filtres changent : `inputKey` (périmètre,
  filtres, nombre de chaînes, langue), **seulement une fois le chargement de la playlist terminé** (`TvViewModel.playlistSettled`, faux tant
  qu'aucun `refresh` n'a abouti et pendant chacun : un nombre de chaînes provisoire ne relance jamais le tri) ; règle `autoSortNeedsPass`. Le rafraîchissement iptv-org ne relance plus le tri (lu au prochain recalcul) ;
  un simple rechargement du snapshot n'en relance pas. Préférence lue en `Boolean?` (`autoSortPref`) : tant qu'elle vaut `null`, une catégorie
  `auto:*` restaurée n'est pas ramenée à « all » et le cache n'est pas vidé.
- **Déplacement de chaînes (TV, appui long OK → `ChannelContextMenu`)** : « Déplacer la chaîne » (TiviMate, `ChannelMoveSession`) marche dans
  Favoris, groupes fournisseur `grp:*` et groupes du tri auto `auto:*` ; en multi-sélection, « Déplacer (N) » regroupe la sélection en un bloc
  (`movingIds`) que Haut/Bas déplacent, OK valide, Retour annule. « Changer de catégorie » (seul ou « (N) ») ouvre la liste des destinations
  dans le même panneau (`moveTargets`, LazyColumn ; Retour/Gauche revient aux actions) : groupes `auto:*` (tous) si le tri auto est actif, sinon
  groupes fournisseur visibles ; « Remettre dans sa catégorie d'origine » si la chaîne a déjà été déplacée.
  Persistance : `ChannelLayout` (data/model, `placement` id → catégorie, `order` par groupe auto), DataStore local par profil
  `iptv_channel_layout` (`IptvRepository.observeChannelLayout/updateChannelLayout`, non synchronisé cloud ; décodé seulement quand la clé
  change, sur `Dispatchers.Default`). Ordre des groupes fournisseur :
  toujours `setGroupChannelOrder` (synchro ARVIO Web) ; Favoris en bloc : `setFavoriteChannelOrder`. Application sans nouveau scan (tous paliers) :
  `applyAutoSortLayout` sur les ids de `AutoSortRows` (`displayAutoSortRows`, variantes FHD/HD/SD suivies), `applyGroupPlacements` dans le
  groupe `grp:*` ouvert (chaînes ajoutées lues sur IO, montrées comme membres du groupe). Le fournisseur n'est jamais modifié : désactiver le tri
  auto réaffiche ses groupes (avec les seuls placements `grp:*`). Test : `ChannelEditingTest`.
- **Catégories fournisseur Films / Séries (latence)** : `SearchViewModel.openIptvCategory` sert depuis un cache LRU (12 rangées, clé =
  `IptvRepository.vodCatalogScopeKey()` (profil + sources actives) + type + catégorie ; une requête plus ancienne ou annulée ne publie jamais,
  jeton `iptvCategoryRequest`) puis, sinon, publie d'abord les 12 premiers titres résolus (`MediaRepository.loadIptvCategoryRow(onFirstTitles)`), puis la page
  de 60 : deux mises à jour au plus. Résolution TMDB (`resolveVodSeeds`) limitée par `PerformanceTier.artworkConcurrency` (1/2/3). Tout le travail reste sur IO ; `SearchScreen` mémorise `historyRow` et les rangées (`browseCategories`)
  pour ne pas les reconstruire à chaque recomposition.
- **Premier lancement, QR code** (`ui/screens/setup/RemoteSetupScreen.kt`) : la page téléphone envoie nom, URL du serveur, identifiant,
  mot de passe, EPG, puis **DNS 1 / DNS 2** facultatifs (champs 5 et 6, `remoteSetupDns`) ; une IPv4 valide est appliquée via
  `SettingsViewModel.addRemoteIptvPlaylist(entry, dns)` (même effet que Réglages > DNS personnalisé, `saveCustomDns` attendu dans la même
  tâche **avant** l'enregistrement de la source : le 1er téléchargement n'utilise jamais le DNS du FAI) ; vide ou invalide → DNS inchangé.
  Test : `RemoteSetupDnsTest`.
- **Fluidité** : durées d'ouverture/fermeture des panneaux et overlays TV via `AnimationConstants.overlayMs(ms)` (LITE instantané, BALANCED 60 %, FULL 80 %)
  pour `LiveSidePanel`, tiroir `CategorySidebar`, HUD plein écran, recherche TV ; jamais de `fadeIn()`/`slideIn` sans durée explicite sur TV.
  `FullscreenHud.playbackPositionMs` est un `() -> Long` lu seulement dans le HUD visible (pas de recomposition de `LiveTvScreen` à chaque tick) ;
  l'horloge du HUD ne tourne que s'il est affiché. Pas d'animation infinie en LITE (pastille LIVE du Hero fixe).
  Navigation TV : onglet → onglet sans transition (`tvTabSwitch` dans `AppNavigation`, sinon deux gros écrans composés pendant le fondu) ; autres fondus TV via `overlayMs`.
  Accueil : l'index de focus (`currentRowIndex/currentItemIndex`) n'est jamais lu directement dans le corps de `HomeScreen` (`derivedStateOf` : `focusedCategory`, `focusedHomeItemState`, `focusedHasCardTrailer`), sinon chaque appui D-Pad recompose tout l'écran.
  SQLite : jamais une lecture > 2 Mo d'un coup (`CursorWindow: Window is full` = requête relancée à chaque remplissage) : programmes EPG par
  `IptvEpgIndex.PROGRAM_READ_CHANNEL_CHUNK` (32 chaînes), `IptvChannelStore.loadAll` par pages de 1000 sur la clé `ord`. Catalogue séries du résolveur VOD
  dans `cacheDir/iptv_series_catalog_<hash>.json` (lu/écrit en flux), jamais dans des SharedPreferences (gardées entières en mémoire) ; test `IptvVodQualityCacheTest`.
  Films ↔ Séries : `SearchViewModel.selectType` ressert les rangées, logos et « Nouveautés » de l'onglet quitté (`typeSnapshots`, 10 min, clé type + genres + langue) sans réseau.
- **Guide des actions TV** (`LiveTvScreen`) : `actionGuideNowNext` est un `GuideOverlay` (EpgProgramActions.kt, lecture par clé, égalité
  par identité), jamais une copie de `snapshot.nowNext` ; la table des clés d'identité EPG n'est construite (lazy) qu'à la première action.

- **Chaînes launcher Android TV** (`data/repository/LauncherVodChannels.kt`, objet sans Hilt) : « Nouveautés Films » / « Nouveautés Séries » (chaînes preview `otvo_vod_new_movies`/`_series`, 15 cartes max, titre + affiche URL + synopsis 200 car.), publiées après `HomeViewModel.observeIptvVodHomeRows` et par `LauncherVodChannelsWorker` (périodique 12 h, réseau requis, ignoré en LITE). Clic → `arvio://continue/<type>/<id>` (fiche détail, même lien que Continuer à regarder). Réglages > Apparence ligne 66 (préférence appareil `launcher_vod_channels`, activée par défaut) : Off supprime les chaînes et annule le worker ; On lance `ACTION_REQUEST_CHANNEL_BROWSABLE` pour chaque chaîne non visible. Liste vide = cartes précédentes gardées.
- **Filtre Enfants au démarrage** (`KidsContentFilter`) : niveau initial lu dans le miroir `kids_content_level` (dernier niveau vu,
  mis à jour à chaque changement) ; la lecture bloquante du profil (1 s max) ne sert plus qu'au tout premier démarrage sans miroir.
- **Telegram retiré du binaire** : pas d'identifiants officiels, donc `libtdjni.so` est supprimé de `jniLibs` (≈ 39 Mo ARM) ;
  `TelegramClient.isAvailable` attrape l'absence et désactive l'intégration. Ne pas réajouter la lib sans identifiants valides.
  `unraid/`, `ca_profile.xml`, `templates/` restent : référencés par `scripts/*unraid*` (outillage ARVIO Web, hors APK).
- **CI GitHub** : seul `actionlint.yml` est gardé. Les workflows ARVIO (déploiement web/Cloudflare `deploy-web`, `deploy-resolver`,
  image Unraid GHCR `unraid-web`, `build-check` des sites, `labeler`) sont supprimés : ils publiaient vers l'infrastructure d'ARVIO.
- **Traitement audio global** (`util/AudioProcessing.kt`) : profils `AudioProfile` BALANCED (« Activé — Équilibré / réduction des pics ») / VOICE (« Voix claires ») / OFF, préférence appareil (SharedPreferences `otvo_audio_processing`, Réglages > Lecture ligne 67, OK fait défiler) ; sans choix : BALANCED, OFF en LITE. `AudioProcessingEffect(exoPlayer, boostMb)` dans `PlayerScreen` (Films/Séries, mobile inclus ; porte aussi l'amplification `volume_boost_db` et la bascule « normalisation » : **un seul** `LoudnessEnhancer` par session, un 2e partagerait le moteur et le couperait en se libérant) et `LiveTvScreen` (direct, replay, Sports) : suit `onAudioSessionIdChanged`, libère à la sortie. `LoudnessEnhancer` +5 dB min. (compresseur/limiteur intégré) + `Equalizer` 1-4 kHz en VOICE. **Jamais `DynamicsProcessing`** : il déclare `EFFECT_FLAG_VOLUME_CTRL` et bloquait Volume +/- sur la Shield. Tout échec = repli silencieux sans effet. Sans action en passthrough HDMI (AC3/E-AC3/DTS) et avec le moteur non-ExoPlayer.

- **Mise à jour GitHub** (`updater/`, déjà présent) : `HomeViewModel.checkForAppUpdates(silent = true)` 10 s (15 s faible RAM) après l'ouverture de l'Accueil,
  en tâche de fond ; `AppUpdateRepository.getLatestUpdate` interroge `releases/latest` de `itschamo/oTVo` (`GITHUB_OWNER/REPO`) avec `callTimeout` 6 s ;
  hors ligne/échec = rien. Nouvelle version → `AppUpdateModal` (Télécharger → `ApkDownloader` dans `cacheDir/updates` → `ApkInstaller`, FileProvider,
  autorisation « sources inconnues » demandée si besoin, contrôle de signature) ; « Ignorer » mémorise le tag. Le flavor `play` a `SELF_UPDATE_ENABLED = true`
  et garde `REQUEST_INSTALL_PACKAGES` + `ApkInstallReceiver` (oTVo n'est pas sur le Play Store ; une vraie installation Play reste exclue).
  Comparaison `VersionUtils.isRemoteNewer(tag, versionName)` : **`versionName` doit suivre le tag de release (`1.2.1` ↔ `v1.2.1`)** ; à chaque release,
  monter `versionName` **et** `versionCode`, publier l'APK en asset de la release GitHub.
- **Recherche globale (TV)** : rangées Films, Séries, puis Chaînes, Replay, Sports. Noms de flux affichés via `util/StreamName.display` (sans « |FR| » ni « [P.TV] » ; une chaîne sans programme affiche son groupe, pas « Film ») ; test `StreamNameTest`.
  En recherche, l'image du Hero (`BrowseHeroBackdrop`) commence sous le champ de recherche. `MediaCard` retire le titre de secours dès que l'image est chargée (il transparaissait sous les logos).
  Séparateurs fournisseur (« •●★-----|FR| CINEMA-----★●• », « ##### ») écartés à l'import Xtream/M3U et des caches (`isProviderSeparatorName`) ; test `ProviderSeparatorTest`.
  TV : le tiroir des catégories se replie tant que la pilule a le focus (il transparaissait derrière).
- **Libellés traduits à l'affichage (Lot 3)** : rangées Sports par id (`sportsRowTitle`), genres de la fiche détail via `movieGenreNameRes`/`tvGenreNameRes`,
  « Director » (donnée TMDB du 1er membre) → `cast_director`, genre de chaîne TV → `liveGenreLabel` (jamais `genre.name`), temps restant TV →
  `timeRemainingBadgeLabel`, valeurs de Paramètres (Unlimited, Landscape/Poster, System/Custom DNS) via `localizeSettingValue`.
  Dates : `formatEpisodeAirDateLabel` formate dans la locale par défaut (langue de l'app) et relit les dates de sortie stockées en anglais (« 12 Jan 2025 ») ;
  les tests `EpisodeAirDateTest` fixent `Locale.US`.
- **Lecteur, boutons ±** : flèche `Replay` (miroir pour avancer) + chiffre tiré de `PLAYER_SEEK_STEP_MS` (60), plus d'icône « 10 ». Le PiP garde Replay10/Forward10 (il saute bien de 10 s).
- **Sports, variantes** : FHD/HD/SD d'une chaîne d'une même playlist = une entrée (`sportsChannelVariants`, clé `sportsChannelVariantKey`) dans le compteur
  des cartes, le Hero et le dialogue (la copie confirmée puis la meilleure qualité est lue ; qualités listées sous le nom). Test `SportsChannelVariantsTest`.
  Cartes : le nom du sport est omis dans la rangée de ce sport, le diffuseur/compteur est plafonné pour laisser la place à la compétition.
- **Accueil, Hero borné** : `HomeHeroLayer` s'arrête au-dessus de la rangée (`homeRowsViewportHeight`, même calcul que les rangées), le synopsis cède en premier (`weight(fill = false)`). La carte bande-annonce agrandie : son image 360 dp (`featuredCardImageUrl`) est préchargée pendant le délai de focus (plus de carte noire).
- **Chaînes favorites sur l'Accueil** : désactivées par défaut (`iptv_favorites_on_home` absent = `false` partout : `HomeProfilePreferences`,
  `HomeViewModel.isIptvFavoritesOnHomeEnabled`, `SettingsViewModel`, `CloudSyncRepository`) ; activables dans Paramètres > TV. Test : `HomeProfilePreferencesTest`.
- **Films / Séries, focus initial** : la rangée fournisseur « Nouveautés » arrive après les rangées TMDB et s'insère en rangée 0 ; quand elle apparaît
  (rangée 0 focalisée, pas de requête), le focus revient sur son 1er titre ; tant qu'elle charge (`SearchUiState.iptvNewRowPending`), les rangées TMDB attendent (indicateur de chargement, 2,5 s max, `NEW_ROW_MAX_WAIT_MS`) pour arriver dans leur ordre final sans saut (`LaunchedEffect(uiState.iptvNewRow?.id)`), et `RowsLayer` suit une rangée
  remplacée à l'index ciblé (`lastAppliedRowId`) : sinon la liste à clés restait sur « Tendances » sans focus pendant que le Hero montrait les Nouveautés.
- **Add-ons externes (Stremio) retirés** : plus de section « Addons » dans Paramètres (TV et mobile), plus de lien `stremio://` (manifeste),
  plus de bouton « réglages des add-ons » du lecteur. `StreamRepository.installedAddons` ne garde que les add-ons `SUBTITLE` (OpenSubtitles) :
  catalogues, flux, sports et musique par add-on ne sont plus interrogés ; les add-ons enregistrés restent stockés (`personalAddons`) mais inactifs.
  Le moteur et ses écrans (`StremioAddonsSettings`, `CommunityAddonsBrowser`…) restent dans le code, injoignables. « Intégrations de flux » et la VOD IPTV inchangées.

## Build & Déploiement Shield
- **Git** : `origin` = dépôt public de l'utilisateur `itschamo/oTVo` (branche `refonte-ui`, releases `v1.x` ; les tags locaux `v2.x` viennent d'ARVIO).
  Pousser seulement sur demande ; ne jamais réajouter le dépôt ARVIO d'origine ni committer l'IP de la Shield (dépôt public).
  Dernière version : **v1.2.4** (`versionCode` 325, commit `9a3fba085`, 2026-12-20) ; avant une release, vérifier que le tag `v<versionName>`
  n'existe pas déjà sur origin (`git ls-remote --tags origin`), sinon monter la version. `gh` (GitHub CLI) n'est **pas installé** sur cette machine :
  publier la release via le site GitHub, ou installer `gh` puis `gh release create v1.x.y <oTVo.apk> --repo itschamo/oTVo --target refonte-ui`.
- `JAVA_HOME="%USERPROFILE%\.jdks\jdk-21.0.13.1+2"` (le JBR d'Android Studio est en Java 25, refusé par Gradle 8.13).
- **Signature** : keystore dédié `%USERPROFILE%\.android\keystores\otvo-release.jks` (PKCS12, alias `otvo`), lu via `keystore.properties`
  à la racine (chemin + mots de passe). Les deux sont hors Git (`.gitignore` : `keystore.properties`, `*.jks`, `*.keystore`) : ne jamais les committer,
  garder une sauvegarde hors machine (perdre la clé = plus de mise à jour possible sans désinstaller l'app).
  `validateReleaseCloudSecrets` ne fait qu'avertir pour Telegram/Trakt (pas d'identifiants officiels) ; `APP_ANON_KEY` reste exigée.
- APK signé : `./gradlew assemblePlayRelease --offline` (JDK 21, ~10-13 min, validé le 2026-12-20 en v1.2.4, ~50 Mo ; ne pas l'installer sur la Shield sans demande) → `app/build/outputs/apk/play/release/app-play-release.apk`.
- `./gradlew assemblePlayDebug --offline` sans `--no-daemon` : mémoire et cache réglés dans `gradle.properties`
  (Gradle 6 Go — à 3 Go R8 manque de mémoire et le build release se fige —, démon Kotlin 4 Go). Retirer `--offline` seulement si une dépendance manque.
  APK : `app/build/outputs/apk/play/debug/app-play-debug.apk`.
- Déploiement : `"$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" connect <IP_SHIELD>:5555` puis `install -r -d <apk>`.
  L'IP DHCP de la Shield change (vue en `<IP_SHIELD>`) : si elle ne répond pas, vérifier `adb devices`.
  La Shield a la **release** signée : un APK debug y est refusé (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`, signatures différentes). Installer la release
  (`assemblePlayRelease`, ~20 min), jamais désinstaller pour passer au debug (efface playlists, profils, favoris, rappels).

## Conventions
- Fichiers en CRLF ; garder les commentaires « pourquoi » d'une ligne ; réutiliser les helpers existants (`CardArtworkLookup`, `PerformanceMode`, `IptvEpgIndex`).
- Tests unitaires : `app/src/test/kotlin/...` (JUnit4 + Truth), p. ex. `LiveNowSectionsTest`, `FreeEpgFallbackTest`.
  Suite complète validée le 2026-12-14 : `./gradlew testPlayDebugUnitTest --offline` (JDK 21, ~15 min, 3612 tests). Échecs **d'environnement Windows**, hors code :
  tests de captures Robolectric (`MusicScreenshotTest`, `LiveGuideScreenshotTest`, `SportsGuidePaneScreenshotTest`, `ArvioFocusableTest` :
  `robolectric-nativeruntime.dll` absente) ; `HomeProfilePreferencesTest` peut échouer selon l'ordre des classes (Conscrypt « Not a Conscrypt trust manager »)
  et passe seul. Lot ciblé des fonctions récentes :
  `--tests "com.arflix.tv.util.FuzzySearchTest" --tests "com.arflix.tv.data.repository.SportsRemindersTest" --tests "com.arflix.tv.ui.screens.tv.live.EpgProgramActionsTest"
  --tests "com.arflix.tv.ui.screens.tv.live.EpgGridActionTest" --tests "com.arflix.tv.ui.screens.search.*" --tests "com.arflix.tv.data.repository.OtvoSportApiTest"
  --tests "com.arflix.tv.ui.screens.tv.live.ApiSportsCatalogueTest" --tests "com.arflix.tv.util.HomePresentationMigrationTest"
  --tests "com.arflix.tv.ui.screens.tv.live.LiveAutoSortTest" --tests "com.arflix.tv.data.repository.IptvRepositoryStalkerVodTest" --tests "com.arflix.tv.data.repository.IptvAccountInfoParserTest"` (+ `HomeProfilePreferencesTest` seul).
  Échecs connus hors code : `SaferAddonSyncAndVodCatalogTest` (2 tests add-ons, échouent aussi avant les changements du 2026-12-20).
  Une date de fixture ne doit jamais dépendre de l'horloge réelle (`ReleaseCalendarRepositoryTest` figé dans son mois de fixture).
- Navigation : `Sidebar.kt` ne contient plus que l'enum `SidebarItem` (l'ancien composable `Sidebar` est supprimé ; la pilule est `AppTopBar`).
- Code mort retiré après l'audit du 2026-12-03 (tag de sauvegarde `backup/avant-audit-2026-12-03`) : ne pas recréer `TopBarClock`,
  `PremiumEffects`, `PlayerLoadingScreen`, `ArvioTvPlayer`, `TouchCategoryRail`, `FullscreenSourcesDialog`, etc. sans usage réel.
  Audit du 2026-12-11 : supprimés `player/tv/TvPlayerControls|TvPlayerOverlays|TvPlayerPanels` (le lecteur TV est dans `PlayerScreen`),
  `SportsRepository.loadGuideArtwork/loadAddonGuideArtwork` (illustrations Sports = `SportsDbArtwork` seul), déplacement favori ±1 (`moveFavoriteChannelTo` seul).
  Horloge du lecteur : `LaunchedEffect(clockFormat)` + `rememberUpdatedState`, jamais relancée à chaque tick de position.
- **ARVIO Cloud retiré des Réglages** : plus de ligne/carte/dialogue Cloud dans Paramètres > Compte (TV : index 0..18 dans `AccountsSettings` et le `when` des touches, max `"accounts" -> 18` ; mobile : plus de sous-page « Cloud Sync & Account ») ni `autoCloudAuth` dans la route Réglages. Le moteur (CloudSyncRepository, AuthRepository, synchro, appairage TV/profils) reste ; la connexion Cloud ne passe plus que par la sélection de profil.
  Sans session cloud (`CloudSyncRepository.hasCloudSession`), ni `CloudSyncWorker` mis en file ni réessai : l'état reste marqué à pousser, la connexion le pousse (`AuthRepository`).
- Chaînes `live_auto_*` / `live_section_*` : traduites en de, es, it, nl, pt, pt-rPT, pt-rBR, sv, da, el, cs, ja, ko, zh-rCN, zh-rTW, iw (+ fr) ;
  toute nouvelle chaîne du tri auto doit suivre ces langues.
