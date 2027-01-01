# TurboBot

> **v1.11.0 : mise à jour en ligne.** Nouvelle carte **Mise à jour** dans les Paramètres + proposition à l'ouverture (au plus toutes les 6 h). L'administrateur publie depuis l'application Admin un `update.json` **signé** ; l'appli ne l'accepte que si la signature, le produit (`turbobot`), la version et l'adresse (`github.com/rochtony53-hub/Turbobot/releases/download/…`) sont valides, puis revérifie taille et SHA-256 avant d'installer. Android demande toujours de confirmer (et d'autoriser « Installer des applis inconnues » une fois). Le workflow crée la release GitHub `v<versionName>` (changer `versionCode`/`versionName` à chaque version). Aucun changement du robot ni de la licence.

> **v1.10.57** : (1) fenêtre de tâche INCONNUE (ex. « Publie l'image sur ta story ») : le robot attend 2 s, fait défiler, appuie « Annuler la tâche » puis « Oui, annuler la tâche », et continue (jamais d'arrêt) ; (2) vitesse 6 « Éclair ×3 » (défaut) ; (3) économiseur de données (défaut) : plus d'images Instagram ni de vidéos ; (4) fenêtre « Connexion » : si le robot travaille on le voit en direct sans le mettre en pause (bouton « Prendre la main ») ; (5) le site choisi dans la fenêtre est enregistré (Accueil / Navigateurs).

> **v1.10.56 : nouvelle icône OneSpace** (logo fourni par l'utilisateur) : icône du lanceur (adaptative + ronde + classique, 5 densités), logo de l'en-tête de l'Accueil et de l'écran Navigateurs (`robot_logo.png`), `branding/icon-512.png`. Les glyphes monochromes des notifications / du HUD restent des pictogrammes (Android l'exige).

> **v1.10.55 : Accueil avec les navigateurs 1 à 4 (étapes de chacun en direct) ; l'ancien mode devient la 5e option ; guide « mode arrière-plan » pour toutes les marques.**
> - **Accueil → mode « NAVIGATEURS » (par défaut)** : une carte par navigateur (à sa couleur) avec les **étapes en direct** TÂCHE → COMMENCÉ → LIEN → VÉRIF. → SUIVANTE, l'état (EN MARCHE / EN PAUSE / EN ATTENTE mémoire / ARRÊTÉ), les compteurs (session, aujourd'hui, dernière heure, annulées, ignorées, erreurs) et les boutons Connexion / Démarrer-Arrêter / Pause. Le gros bouton démarre ou arrête **tous** les navigateurs configurés (même moteur et mêmes réglages que l'écran Navigateurs intégrés). Remplace le réglage « Navigateur intégré » de 1.10.54 (`WebBotLauncher` supprimé).
> - **ANCIEN MODE (5)** : l'ancien flux est **intact** (TikTok / Instagram / X / Facebook avec curseur, TurboAbonnés en WebView, PR.SOCIAL via l'appli du site) ; on y accède par le sélecteur « MODE DE TRAVAIL » (réglage `Prefs.mode5`, impossible à changer pendant qu'une tâche tourne).
> - **Mode arrière-plan standard** (`BackgroundGuide`) : plus seulement Xiaomi. Boîte « 1 · Batterie sans restriction » + « 2 · Démarrage automatique » qui ouvre l'écran de la marque (Xiaomi, Huawei/Honor, Oppo/Realme, Vivo/iQOO, Tecno/Infinix/Itel, OnePlus, Asus, Samsung, sinon réglages de l'appli) + conseils propres à la marque + rappel de **verrouiller TurboPR dans les applis récentes**. Affiché au premier démarrage, puis simple rappel si la batterie n'est pas autorisée ; bouton de guide sur l'Accueil et sur l'écran Navigateurs.

> **v1.10.54 : les navigateurs ne se font plus tuer par manque de mémoire + l'Accueil (PR.SOCIAL) passe par le navigateur intégré.**
> - **Mise en attente automatique selon la RAM** (`MemGov`) : quand le téléphone manque de mémoire (Facebook, appel, Instagram ouverts…), les navigateurs de rang élevé (4, puis 3, puis 2 ; **le n° 1 ne cède jamais**) mettent le robot en pause **au prochain point sûr** (entre deux tâches), vident PR.SOCIAL / Instagram pour libérer la RAM, puis **reprennent tout seuls** quand la mémoire revient (hystérésis : seuils d'attente 400/550/700 Mo libres, reprise +450 Mo, au moins 45 s d'attente). Une pause voulue par l'utilisateur n'est jamais levée automatiquement ; « Reprendre » force la reprise (pas de nouvelle attente pendant 2 min). Case à décocher dans les Réglages. Statut « EN ATTENTE ».
> - **Conseil selon la RAM** en haut de l'écran Navigateurs (3,9 Go → 2 navigateurs sûrs, 3 en mode économie ; 6 Go → 3 ; 8 Go et plus → 4) et bouton **Xiaomi : démarrage automatique + verrouiller TurboPR** (écran MIUI `AutoStartManagementActivity`, repli : réglages de l'appli).
> - **Accueil (ancien flux) sans l'appli du site** : réglage « Navigateur intégré » (par défaut activé pour PR.SOCIAL, désactivé pour TurboAbonnés qui garde son mode WebView). Le gros bouton lance le **navigateur intégré n° 1** en arrière-plan avec les réglages de l'Accueil (vitesse, limites, écarts, pauses) ; bouton « Connexion dans le navigateur intégré ». Le moteur intégré ne gère qu'**Instagram** : pour TikTok / X / Facebook, désactiver « Navigateur intégré » (flux d'accessibilité inchangé).
> - Tests : `MemGovTest` (91), `ResilienceTest` (+7), brain-test : 3 scénarios mémoire (attente au point sûr, pause utilisateur conservée, mémoire + utilisation manuelle).

> **v1.10.53 : navigateurs intégrés qui tiennent à 3-4 en même temps + palette du HUD pour toute l'appli + liens de parrainage.**
> - **Mode économie** (Réglages du navigateur : Automatique = actif dès 3 navigateurs / Toujours / Désactivé) : Instagram sans images et **vidé entre deux tâches** (le robot recharge le lien à chaque tâche ; jamais dans la fenêtre de connexion manuelle). Moins de mémoire / CPU → les moteurs ne sont plus tués.
> - Le moteur de rendu des WebView garde la **priorité d'une appli au premier plan** (`setRendererPriorityPolicy(IMPORTANT, false)`) même quand la fenêtre fantôme est invisible.
> - **Démarrage décalé** (2,5 s par rang) quand plusieurs navigateurs sont lancés ensemble.
> - **Plus d'arrêt définitif au premier plantage du moteur** : attente croissante (1, 3, 8, 20, 45, 60 s) puis nouvelle tentative ; compteur remis à zéro après 10 min stables ; abandon seulement au 15e plantage d'affilée. Chien de garde plus réactif (réveil à 45 s, refonte à 150 s).
> - **Diagnostic dans le journal** (« Copier le journal ») : version, téléphone, mémoire libre, âge du processus, silence du robot, plantages, batterie sans restriction, événements système (arrêts d'Android, relances, mémoire basse).
> - **Palette du HUD (argile noir + or) pour toute l'appli** (couleurs, boutons, interrupteur marche/arrêt). Défaut = sombre HUD ; le « Mode clair » reste dans les Paramètres et un choix déjà enregistré est conservé.
> - Fenêtre de connexion : menu ⋮ → **Nouveau compte avec lien de parrainage** PR.SOCIAL (`https://pr.social/?ref=94dd77e4`) ou TurboAbonnés (`https://app.turboabonnes.com/r/VGMUHPAL`) ; effacer les données y est aussi.

> **v1.10.52 : navigateurs intégrés — reprise après arrêt d'Android, couleur par navigateur, icônes vectorielles (SVG).**
> - **Le robot ne s'arrête plus en silence** : service `START_STICKY` + état gardé sur disque → si Android tue le processus (mémoire / batterie), le navigateur **reprend tout seul** (max 6 fois par heure, sinon notification « relancez-le »). L'arrêt voulu par l'utilisateur, un jeton expiré ou « objectif atteint » ne sont jamais relancés.
> - **Chien de garde** : le cerveau envoie un état toutes les 2 s ; sans nouvelles pendant 90 s → réveil des WebView (`onResume` / `resumeTimers`), 240 s → les trois WebView sont refaites (6 fois max, puis arrêt avec message). Le sommeil du téléphone (Doze) est détecté pour ne pas relancer à tort.
> - **Wi-Fi maintenu** (WifiLock) en plus du verrou d'éveil. Bouton **Batterie** : demande directe « sans restriction » (REQUEST_IGNORE_BATTERY_OPTIMIZATIONS), vert quand c'est accordé, conseil affiché au démarrage sinon.
> - **Couleur par navigateur** : 1 orange, 2 bleu, 3 vert, 4 rose (carte, titre, notification, cadre + pastille N# de la fenêtre Connexion, barre des fenêtres ouvertes par une page).
> - **Aucun emoji / symbole** dans les écrans Navigateurs : icônes vectorielles Android (SVG) `ic_wx_*` (retour, recharger, accueil, coller, effacer, fermer, aller, +, −). Nouveau bouton **coller** : ouvre le lien copié (ex. lien de confirmation copié depuis l'application e-mail).
> - Lien d'application bloqué (ex. `monappli://…`) : message qui explique quoi faire.
> - Limite connue : écran éteint, Android peut ralentir fortement les WebView ; pour un fonctionnement fiable sur de longues périodes : batterie « sans restriction » + option « Écran allumé » + chargeur.

> **v1.10.51 : navigateurs intégrés — barre du haut compacte, fenêtres des pages (Facebook, liens d'e-mail) et envoi de photo.**
> - Fenêtre « Connexion » : barre du haut sur 2 lignes (~30 dp) : onglets PR.SOCIAL / TurboAbonnés / Instagram + ✕, puis ◀ ⟳ ⌂ 🗑 + adresse + OK. Cartes de l'écran Navigateurs et boutons plus petits.
> - **Fenêtres ouvertes par la page** (`window.open` / `target=_blank` : « Continuer avec Facebook », bouton « Vérifier mon compte » d'un e-mail) : avant, elles étaient jetées ; maintenant elles s'ouvrent plein écran au-dessus de la connexion (✕ Fermer / retour ; se ferment seules quand la page le demande). Seulement quand la fenêtre « Connexion » est ouverte : le robot seul ne change pas.
> - **Choix de fichier** (photo de vérification Instagram, pièce d'identité) : le sélecteur Android s'ouvre ; avant il était annulé automatiquement. Le robot est gardé en pause pendant le choix.
> - Appui long sur un lien = « Ouvrir ici » / « Copier l'adresse ». Liens `intent://` avec adresse web de repli ouverts en web (jamais d'application externe).
> - Limites : Google refuse la connexion dans un navigateur intégré (inchangé) ; la caméra (selfie vidéo) n'est pas autorisée dans cette version.

> **v1.10.50 : écrans Navigateurs intégrés aux couleurs du HUD (argile noir, liseré or, texte or).**
> - Accueil multi-compte, cartes, fenêtre « Connexion » et barre d'adresse reprennent la palette du HUD flottant (fond charbon, or, orange, vert « en cours », rouge « ARRÊT »). Changement d'aspect uniquement : le moteur n'est pas modifié.
> - TikTok / X / Facebook : pas encore dans les navigateurs intégrés (le moteur web ne gère qu'Instagram) ; ils restent gérés par le mode HUD / accessibilité.

> **v1.10.49 : écrans Navigateurs intégrés en style « argile 3D » (comme l'accueil), compteurs par navigateur, barre d'adresse modifiable, bouton flottant multi-compte, Ultra Pro ×5, nouveau numéro WhatsApp.**
> - Chaque carte affiche : session / aujourd'hui / dernière heure, **annulées**, **acceptées (payées)**, **en vérification**, **rejetées**, **solde** (lus sur les pages du site : « Mes tâches » › Statut, et le montant « Solde » / en-tête ; « — » tant que la page ne les a pas montrés ; le solde baisse tout seul après un retrait).
> - Bouton flottant **multi-compte** (icône seule, 4 petites fenêtres) en bas à droite, en face de l'engrenage ; fenêtre « Connexion » : barre d'adresse modifiable (adresse, domaine ou recherche ; file:/javascript:/intent: refusés).
> - Ultra Pro : APK ×3.5 → ×5, moteur ×3 → ×5 ; navigateurs : vitesse 5 et écart entre tâches 0–2 s par défaut. Les temps d'attente imposés (lecture / vérification) ne changent pas. `assets/webbrain/{rules,bot,prefs,brain}.js` ont changé : le dépôt PC (core/) n'a PAS encore ces changements.
> - WhatsApp admin : +261 38 66 103 09.

> **v1.10.48 : navigateurs intégrés — le site se choisit PAR navigateur (comme TurboPR PC).**
> - Chaque carte a deux boutons **PR.SOCIAL / TurboAbonnés** (modifiables quand le navigateur est arrêté ; par défaut PR.SOCIAL). La fenêtre « Connexion » a trois onglets : **PR.SOCIAL, TurboAbonnés, Instagram** : on peut se connecter aux deux sites dans le même navigateur (cookies séparés des autres navigateurs).

> **v1.10.47 : NAVIGATEURS INTÉGRÉS (jusqu'à 4 comptes, en arrière-plan, comme TurboPR PC).**
> - Accueil → **« Navigateurs intégrés »**. Chaque navigateur = un **processus Android séparé** (`:wb1`..`:wb4`) + un **service au premier plan** (`WebBot1..4`) → cookies / sessions **séparés** (un compte par navigateur). PR.SOCIAL ou TurboAbonnés au choix, Instagram dedans. Connexion **e-mail + mot de passe** (bouton « Connexion » : la connexion Google est refusée par Android dans un navigateur intégré), Cloudflare / codes : à faire à la main.
> - Le « cerveau » est le **vrai moteur de TurboPR PC** (`assets/webbrain/` = copie de `core/` du dépôt PC : rules, pagescript, bot, chrome-adapter, prefs ; à garder identiques) dans une WebView invisible ; `WebHost` pilote les pages (lecture, appuis tactiles réels avec repli JavaScript automatique, popups, retour).
> - Arrière-plan : mini-fenêtre flottante (permission « Afficher par-dessus les autres applis ») + service au premier plan + verrou d'éveil. Affichage : fantôme taille réelle (défaut) / 1 px / aperçu miniature. Réglages par navigateur : site, vitesse, abonnement / J'aime, limite par heure et par jour, écarts, pauses, mode test, écran allumé, mode d'appui. Le jeton est seulement LU (arrêt « Jeton expiré » en route) ; licence / signature inchangées.
> - Testé : compilation complète + moteur dans un vrai Chromium en format téléphone 412×860 contre de faux PR.SOCIAL / TurboAbonnés (`tests/android-web/brain-test.js`, 42 vérifications). **Non testé sur un vrai téléphone** : rendu de la WebView en fenêtre flottante, appui tactile réel, mémoire à 4 navigateurs, DOM d'Instagram web mobile.

> **v1.10.46 : limite de tâches PAR HEURE + fin du blocage sur « Portefeuille ».**
> - **Paramètres → Protection : « Limite de tâches par heure (0 = illimité) »** (ex. 50). Fenêtre glissante de 60 minutes : quand la limite est atteinte, le robot ne commence plus de nouvelle tâche (statut « Limite 50 tâches/heure atteinte : reprise dans 12 min 05 s »), puis reprend tout seul dès qu'une place se libère. Une tâche déjà commencée est toujours terminée. « Dernière heure : N/50 » sur l'accueil.
> - **TurboAbonnés** : la page « Portefeuille » (Adresse de retrait, Retirer … maintenant) était prise pour la liste des tâches (elle contient « Disponible maintenant » et « 13 tâches ») : le robot la faisait défiler sans fin. Elle est maintenant reconnue, le robot touche l'onglet « Tâches ». De plus, quand il ne trouve plus de tâche, il ne passe plus par Portefeuille / Accueil / Vues : il reste sur « Tâches » (défilement, flèche de page suivante, retour à la 1re page).
>
> **v1.10.45 : J'aime Instagram sans « décoche » (un seul appui sur le cœur).**
> - Le cœur de certains reels garde le même libellé après le J'aime (il reste « J'aime ») : le robot croyait que le J'aime n'avait pas pris et **appuyait une 2e fois (ce qui retire le J'aime)**, en boucle. Maintenant : **un seul appui**, puis lecture de l'état par la **couleur rouge** du cœur (Android 11+) et par le **compteur** (53 → 54). Un 2e appui n'est fait que si le cœur est **vraiment resté blanc** / le compteur exact n'a pas bougé ; si l'état est illisible, **aucun 2e appui** : retour à PR.SOCIAL / TurboAbonnés pour **Vérifier**. Si on rouvre le lien d'une tâche déjà aimée, le robot **ne retouche pas** le cœur.
> - Garde-fou en plus de la v1.10.43 : si une tâche d'un réseau / type **décoché** est quand même ouverte dans l'appli (TikTok, X, Facebook, Instagram), elle est **abandonnée sans rien faire** ; la liste TurboAbonnés ignore aussi les réseaux décochés.
> - Testé sur téléphone **simulé** (IgLikeSim : libellé fixe, compteur, appui perdu, 2e visite, décoche) : ce n'est pas un vrai téléphone.

> **v1.10.44 : cases de saisie lisibles (mode clair).**
> - Les cases où l'on tape (**jeton de licence**, valeurs des Réglages : pauses, délais, limites, commentaires) restaient NOIRES en mode clair avec un texte foncé : chiffres et jeton illisibles. Elles sont maintenant gris très clair (bordure grise) avec le texte foncé ; le mode sombre ne change pas. Les puces du menu ≡ du bloc flottant gardent leurs couleurs d'origine.

> **v1.10.43 : types décochés jamais faits, Ultra Pro plus rapide (demandé, rien d'autre touché).**
> - **Menu ≡ : un type / réseau décoché (ex. TikTok · Abonnement) n'est plus jamais fait.** PR.SOCIAL : une fenêtre « Commencer » ouverte toute seule (ex. par « Tâche suivante » du site) d'un type ou réseau décoché est maintenant **fermée sans être commencée** (avant, seules les tâches déjà commencées ou inconnues étaient écartées). Dernier garde-fou (PR.SOCIAL et TurboAbonnes) : quand le robot lit le **lien** de la tâche (tiktok.com / instagram.com), si ce réseau ou ce type est décoché la tâche est **annulée** (« Annuler la tâche ») avant d'ouvrir TikTok / Instagram. Une ligne « S'abonner » / « Liker » **sans nom de réseau** déjà annulée pour cette raison n'est pas reprise pendant 2 min. Journal : « Menu : type décoché → tâche annulée ».
> - **Ultra Pro : ×3.5** (avant ×3.0). Seules les attentes courtes entre deux lectures sont raccourcies ; la lecture de l'écran, la vérification de chaque étape, l'attente entre deux tâches (protection du compte) et le plancher de 450 ms entre deux gestes (anti double-tap de Chrome) ne changent pas. Les autres vitesses ne changent pas.
> - Non testé sur un vrai téléphone : tests JVM (Rules, Licence) seulement ; le code du service n'est compilé qu'avec des stubs.

> **v1.10.42 : Instagram « Connaissez-vous X ? » et profil restreint.**
> - **Feuille « Connaissez-vous X ? »** (après « Suivre ») : le robot appuie **« Suivre quand même »** (confirmation de l'abonnement), **jamais « Annuler »**.
> - **« Profil restreint — Vous devez avoir au moins 20 ans pour voir ce profil »** : tâche laissée tout de suite et retour vers le site (avant : le robot restait bloqué sur la page).

> **v1.10.41 : liste sans fin, J'aime des reels, interface claire.**
> - **Recherche de tâches (PR.SOCIAL et TurboAbonnés, y compris la nouvelle interface « Vues / Tâches »)** : quand la page n'a rien d'acceptable, le robot passe à la **page suivante** (flèche de droite du pied de liste « 1–10 sur 318 », avec ou sans texte), remonte en haut de la nouvelle page, la redescend en cherchant, puis recommence. Dernière page (« 81–87 sur 87 ») : retour à la 1re page par la flèche de gauche, et on repart. Avant, il revenait en arrière toutes les 3 pages et tournait entre les pages 1 à 4.
> - **J'aime Instagram** : le cœur d'un **reel / d'une vidéo** (colonne de droite) et celui d'une **photo** (barre sous l'image) sont trouvés par leur libellé (« J'aime », « J'aime, 1,2 k »…) ou, sans libellé, par leur position à côté de « Commenter » (un seul appui, jamais deux). Photo dont la barre est sous le bord de l'écran : il descend. Rien de lisible : double appui sur la publication (ne retire jamais un J'aime).
> - **« Ajouter une capture d'écran »** : le robot relit l'écran avant d'appuyer et refuse tout appui qui tombe dans la zone d'« Annuler la tâche » ; libellés plus larges (« Ajouter capture… », « Joindre une capture… »).
> - **Interface** : logo TurboPR petit et fixe, panneaux arrondis, mode clair par défaut (réglage « Mode clair » dans Paramètres → Outils pour revenir au sombre).
> - Testé sur téléphone **simulé** (tests/sim : PagerSim, IgLikeSim) : ce n'est pas un vrai téléphone.

> **v1.10.40 : X commentaire, le toast « Voir le post » est touché AUSSITÔT (il disparaît en 1 à 2 s).** Avant, après « Répondre », le robot attendait
> la fin du geste (450 ms), puis DEUX lectures identiques de l'écran, puis le glissement du curseur (~280 ms) : le toast avait déjà disparu.
> Maintenant : (1) à chaque évènement d'accessibilité de X (dès que le toast apparaît) ET au tout début de chaque tick, avant tous les garde-fous,
> le robot cherche le bouton du toast (« Voir le post », « Voir la publication », « Voir le tweet », « View post », texte combiné, ou « Voir » / « Afficher »
> seul dans la moitié basse) ; (2) il fait un clic d'accessibilité IMMÉDIAT (sans coordonnées), sinon un tap direct sans glissement de curseur ;
> (3) il lit aussi les autres fenêtres de X (toast dans sa propre fenêtre) ; (4) 1er contrôle 250 ms après « Répondre » (au lieu de 400). Seulement dans les 12 s
> qui suivent l'envoi d'une réponse X. Rien d'autre n'est modifié (le chemin de secours : réponse dans le fil / réouverture, reste identique).
> Simulation (`tests/run-sim-tests.sh`) : 18 scénarios de toast (apparaît à +300 ms, reste 0,6 à 5 s, lecture lente, textes et structures différents, fenêtre séparée) :
> le code 1.10.39 échoue sur les toasts ≤ 0,9 s (la tâche ne se termine jamais) ; 1.10.40 les touche tous. Ce n'est PAS un vrai téléphone : le vrai toast de X n'a jamais pu être lu.

> **v1.10.39 : sélecteur de photos, « OK » en bas introuvable (vidéo du client) + simulateur de téléphone.** Sur certains téléphones la barre du bas
> « × 1  Prévisualiser  [OK] » n'est PAS (ou mal) exposée à l'accessibilité : le robot choisissait la photo puis restait immobile, sans valider.
> Maintenant, si le bouton « OK » n'est pas lu : (1) n'importe quel bouton cliquable à droite de la barre du bas ; (2) appui à droite de la ligne
> « Prévisualiser » ; (3) puis la barre flottante du bas (≈ 88, 90,5 et 93 % de la hauteur), puis le OK du haut ; jusqu'à 8 essais. Le 2e appui sur une
> image déjà choisie (qui la DÉSÉLECTIONNE sur Android 14) n'est plus fait quand un signe de sélection existe.
> **Nouveau : `tests/run-sim-tests.sh`** = le VRAI service tourne sur un faux téléphone (PR.SOCIAL / TurboAbonnes ↔ X / Facebook ↔ sélecteur de photos ↔
> capture d'écran Android) : X commentaire / J'aime / Abonnement et Facebook abonnement, avec 4 types de sélecteur et 6 positions de la barre du bas,
> avec ou sans l'interface de capture au premier plan : 255 vérifications, 0 échec. Ce n'est PAS un vrai téléphone : seulement la cohérence du robot avec les écrans reconstitués.

> **v1.10.38 : sélecteur de photos « × 1  Prévisualiser  [OK] » (Android 14+ / One UI)** : sur ces téléphones le bouton **OK** est tout en BAS de l'écran
> (même ligne que « Prévisualiser »). Avant, le robot ne cherchait OK que dans la moitié haute de l'écran : il ne le trouvait pas et touchait un endroit
> sans effet, la photo restait choisie mais jamais validée. Maintenant : (1) le OK qui est sur la même ligne que « Prévisualiser » ; (2) sinon le OK du haut
> (sélecteur classique, inchangé) ; (3) sinon le OK le plus bas ; (4) si OK n'est pas lu mais « Prévisualiser » oui : appui à droite sur sa ligne.
> Rien d'autre n'est modifié (capture, X, Facebook, Instagram, TurboAbonnes). Non testé sur téléphone réel : seulement tests JVM (RulesFlow 204/0).

> **v1.6.0 : licence par jeton**, comme AfreeBot. Les jetons sont créés dans l'application **Admin** (AfreeBot / TurboBot dans le même admin).
> Un jeton = une date limite absolue (+ heure limite possible, ex. essai « 0 jour 2 heures »), lié au téléphone et à TurboBot.
> L'activation lit l'heure EN LIGNE (réinstaller ou reculer l'horloge ne rend aucun jour). Sans licence valable, le robot ne démarre pas ;
> si elle expire en cours de route, il s'arrête.
>
> **Installer la clé publique (une seule fois)** : dans l'Admin, Réglages > Clé > « Copier la commande Termux (installer la clé dans TurboBot) »,
> puis la coller dans Termux. Tant que la clé n'est pas installée, l'application affiche « Licence non configurée ».
> Le code appareil affiché dans « Licence » commence par `TB-` (ex. `TB-A1B2-C3D4`) ; il est différent de celui d'AfreeBot sur le même téléphone,
> donc un jeton AfreeBot ne marche pas dans TurboBot (et inversement).

> v1.4.0 : deux sites (TurboAbonnes et PR.SOCIAL), interface gamer, bouton POWER, bouton flottant Paramètres, panneau de mouvement flottant, vitesse réglable.

Robot d'accessibilité Android pour les tâches « S'abonner sur Instagram » de TurboAbonnes
(site ouvert dans le navigateur). Même principe qu'AfreeBot.

## Discipline d'action (v1.2)
Le robot lit l'écran, attend qu'il soit **stable** (2 lectures identiques), fait **une seule action**, puis
attend que l'écran **change** avant la suivante (nouvel essai avec une autre méthode si rien ne bouge).
Tant qu'une fenêtre de tâche est ouverte, il ne touche jamais la liste derrière elle.

## Types de tâches gérés
- « S'abonner sur Instagram » (Suivre) et « Liker sur Instagram » (coeur de la publication).
- Les autres tâches (partage, etc.) ne sont jamais ouvertes ; si l'une est déjà en cours, le robot
  fait « Annuler la tâche » puis « Oui, l'annuler ». Sans tâche connue visible, il fait défiler la liste.

## Ce qu'il fait (boucle)
1. Touche la première tâche de la liste (montant en €), puis **Commencer**.
2. Touche l'icône ↗ à côté du lien `instagram.com/...` (ouvre Instagram).
3. Dans Instagram : touche **Suivre** (une seule fois, jamais les suggestions).
4. Revient à TurboAbonnes (lancement direct du navigateur, sinon applications récentes, sinon retour).
5. Touche **Vérifier mon abonnement**, puis **Tâche suivante**, et recommence.

## Protection du compte Instagram (réglable)
- Limite de tâches par jour (défaut 100), attente aléatoire entre tâches (3–6 s),
  pause longue toutes les 40 tâches (60–120 s).
- Arrêt immédiat si Instagram affiche « Action bloquée / Réessayer plus tard ».
- Profil indisponible ou bouton Suivre sans effet : touche « Le lien ne marche pas ».
- Bouton rond ■ flottant pour tout arrêter.

## Installation / build
GitHub Actions construit l'APK (signature stable). Voir `setup-signing.sh` (une seule fois) puis `ship-turbo.sh`.
Aucune donnée n'est envoyée : tout reste sur le téléphone.

## Corrections (v1.4)
- Zoom automatique supprime : plus aucun geste a deux doigts (le pincement zoomait la page Chrome).
- Le robot ne s'arrete plus tout seul sur un bouton « sans effet » : il reessaie
  (simple clic / action d'accessibilite) tant que la tache est activee.
- Retour automatique a l'onglet « Taches » de la barre du bas quand la page ouverte
  n'est pas reconnue (mauvais onglet, « Mes taches », page intermediaire).
- « Mes taches » (historique) est reconnu comme tel : on n'y ouvre jamais de tache,
  on revient a l'onglet « Taches ».
- Liker : « Verifier mon like » (jamais « Annuler ») ; Suivre/Like une seule fois,
  jamais repete ; annulation (avec scroll, sans zoom) reservee aux taches
  partage story/profil.

## Securite des taps (v1.3)
- Jamais deux gestes a moins de 0,9 s (evite le zoom par double-tap de Chrome).
- Faces rouges : « Le lien ne marche pas », « Annule
## v1.3.5
- Detection du zoom : page dezoomee (mise en page ordinateur) ou zoomee (boutons qui debordent) -> un pincement dans le bon sens, au plus 4 fois, puis on s'arrete d'essayer tant que la page n'est pas redevenue normale.
- « Le lien ne marche pas » (et « Oui, le signaler ») : INTERDIT dans le code, aucun clic possible.
- Apres « C'est note » : attente de 5 s avant « Tache suivante ».

## v1.3.7
- Pincement anti-zoom : DOUX (x0,7 ou x1,5 par geste, au plus 4), declenche seulement si un bouton deborde de plus de 12 % de la largeur de l ecran, ou si la mise en page ordinateur est detectee. La v1.3.6 ecartait les doigts x4,7 : zoom enorme.

## v1.3.8
- Plus aucun zoom avant : le robot ne fait QUE dezoomer (deux doigts, gauche + droite qui se rapprochent, distance /2), uniquement quand un bouton (Commencer / Verifier / Tache suivante) deborde ou est coupe sur un bord de l'ecran.
- La mise en page « ordinateur » ne declenche plus aucun geste.
- Sur une page zoomee le robot n'agit pas (les taps tombaient a cote) : il dezoome d'abord, jusqu'a 5 essais espaces de 2,5 s ; puis il continue 30 s avant de reessayer.

## v1.3.9
- Avant de toucher Commencer / Verifier / Tache suivante, le robot relit l'ecran : si le bouton a bouge ou si la page est zoomee, il ne touche rien (evite de toucher « Annuler la tache » par erreur).
- Verification : 4 essais espaces de 8 s (le site met du temps) avant d'annuler.
- Le journal indique maintenant pourquoi un zoom est detecte (bouton, coordonnees, largeur de l'ecran).

## v1.3.10
- « Annuler cette tache ? » : le robot confirme toujours « Oui, l'annuler » et ne remet rien a zero tant que la fenetre est visible (un tap rate est refait). Avant, la tache etait remise a zero juste apres le tap, et un tap rate menait a « Garder la tache » en boucle.
- « Le lien ne marche pas » touche par erreur : jamais « Oui, le signaler » ; « Garder la tache » puis, si le robot voulait annuler, il recommence « Annuler la tache ».
- Controle de position (relecture) etendu a Annuler / Oui, l'annuler / Garder la tache.
- Dezoom preventif a chaque nouvelle page (retour d'Instagram, changement d'ecran de tache), avant de lire et d'agir.
- Chien de garde : aucune action pendant 20 s -> dezoom puis nouvelle lecture.

## v1.3.11
- Ouverture du lien Instagram : d'abord directement par intent (appli Instagram, lien lu en casse d'origine), sans taper l'icone ni le cadre ; 2 essais, puis retour aux taps habituels. Evite les taps rates (et les taps tombes ailleurs).

## v1.3.12
- « Liker » : le robot appuie sur le coeur du POST (celui de la barre d'actions, a cote de Commenter / Partager), plus sur un coeur de commentaire ; le « like fait » est lu sur ce meme coeur. Repli : le coeur le plus haut sous l'entete.
- Fenetre « Le lien n'ouvre pas la bonne page ? » deja ouverte : le robot va jusqu'a « Oui, le signaler ». Le robot n'ouvre jamais cette fenetre de lui-meme.
- Dezoom plus fort (ecartement 86 % -> 30 %), 2 pincements apres le retour d'Instagram ou apres « Tache suivante ».
- Lien : taps « appuyes » (110 ms) sur l'icone ↗ (positions mesurees d'apres tes captures), l'intent direct restant la methode 1.

## v1.3.13
- Lien Instagram : la fin du texte du lien est calculee d'apres les lettres (police du site, calee sur les captures) puis plafonnee avant « Copier » ; l'icone ↗ est visee a ~0,034 x largeur apres le texte, avec balayage (6 positions) et attente + verification entre chaque essai. Avant, l'estimation etait trop courte et les taps tombaient sur le texte, pas sur ↗.
- Ouverture directe (intent) : si Instagram ne se lance pas (blocage Xiaomi), le robot le detecte, l'ecrit dans le journal et passe aux taps.
- Instagram (Suivre / J'aime) : verifie d'abord si c'est deja fait ; sinon un tap, puis retour a Turbo ; si aucun changement visible apres les essais, retour a Turbo quand meme (la verification de Turbo decide au lieu d'annuler).

## v1.4.0
- **PR.SOCIAL** (pr.social) : choix du site sur l'ecran principal (TURBO / PR.SOCIAL, chacun garde son application). Boucle : onglet « Taches » (touche seul si besoin) -> ligne « Abonnement sur Instagram » (avec « places : N ») -> Commencer -> Instagram (ouverture directe avec le @compte lu dans la fenetre, sinon taps sur le lien) -> Suivre -> retour -> **Verifier mon abonnement** -> Tache suivante.
- Page actualisee (bandeau « Tache en cours ») : le robot touche d'abord **Continuer**, puis Verifier.
- « Le lien ne fonctionne pas » : interdit, jamais touche. « Commencer » sans effet 3 fois : la tache est ignoree.
- Instagram : profil deja suivi -> on ne touche plus jamais un « Suivre » de suggestion (correction).
- Interface gamer : gros bouton POWER, bouton flottant PARAMETRES (vitesse, panneau, protection du compte, application, outils, aide).
- Panneau flottant (haut de l'ecran, non touchable) : etapes TACHE / COMMENCER / INSTAGRAM / VERIFIER / SUIVANTE, appuis, nouveaux essais, « Instagram non ouvert ».
- Vitesse : Prudent / Normal (defaut = ancien comportement) / Rapide / Turbo / Ultra Pro. L'attente entre taches (protection du compte) ne change pas.

## v1.4.1
- Reconnaissance stricte de chaque site (TurboAbonnes / PR.SOCIAL) : plus de mélange au retour d'Instagram.
- PR.SOCIAL = appli PWA relancée directement ; TurboAbonnes = Chrome, recherche de l'onglet « Tâches · TurboAbonnes » dans la grille des onglets (défilement bas/haut/bas).
- Page web Instagram : « Ouvrir Instagram » touché automatiquement.
- Bandeau « Tâche en cours / Continuer » géré sur les deux sites ; bandeau exclu des lignes de tâches Turbo.
- Navigation par la barre du bas (onglet Tâches) sur les deux sites ; menu « Plus » refermé, « Déconnexion » jamais touché.

## v1.4.2
- Nouvelle icône TurboPR.
- Plus aucune annulation de tâche connue : en cas de problème, reprise du cycle (lien -> Instagram -> vérifier) ; seules les tâches inconnues sont annulées.

## v1.4.3
- Correctif : le bouton « + / Nouvel onglet » de Chrome faisait croire à la grille des onglets (le robot défilait au lieu de toucher les tâches).
- PR.SOCIAL : la PWA est reconnue même si une ancienne application était mémorisée.

## v1.4.4
- Turbo : nouvelle disposition (lignes « S'abonner » / « Instagram » séparées, « Disponible maintenant »), onglet Tâches touché même sans zone cliquable.

## v1.4.5
- PR.SOCIAL (PWA) s'affiche dans le paquet de Chrome : le site est maintenant reconnu par son CONTENU, plus par le nom du paquet.
- Bouton des onglets Chrome : les pastilles de la page (chiffre 1) ne sont plus prises pour le compteur d'onglets.
- « Ouvrir Instagram » touché dès que la page web Instagram apparaît ; au retour, la page Instagram est fermée par « Retour ».

## v1.4.6
- Récupération progressive : écran figé 30 s -> onglet Tâches, Retour, réouverture du site, nouvelle tâche (journal détaillé à chaque étape).

## v1.4.7
- Onglet Tâches deduit de « Mes tâches » / « Portefeuille » s'il n'est pas lisible.
- Ligne de tâche : si le toucher du titre ne réagit pas, le montant (€ / $) est touché.

## v1.4.8
- Page Instagram restee ouverte : la croix X en haut a gauche est touchee d'abord, puis « Retour ».

## v1.4.9
- « Afficher d'autres tâches » / « Réessayer » touchés (la tâche déjà envoyée est ignorée).
- Liste épuisée : flèche « page suivante » du pied de liste (1–10 sur N).
- Diagnostic : page non reconnue -> aperçu des textes lus affiché dans le panneau.

## v1.4.10
- Turbo : boucle « page Tâches -> liste des onglets -> page Tâches ». Une page non reconnue pendant moins de 7 s (Chrome reconstruit la page) ne déclenche plus la recherche d'onglet.

## v1.4.11
- Icône : logo entier dans la zone sûre (rien de coupé).
- PR.SOCIAL : tâches « J'aime sur Instagram », bouton « Revérifier », avertissement « Un peu trop vite » (attente 6 s avant de revérifier).
- Turbo : si Chrome n'expose pas le contenu de la page, petit défilement pour le réveiller (au lieu de chercher l'onglet).

## v1.4.12
- Turbo : le bouton « Accueil » de la barre Chrome était pris pour un texte PR.SOCIAL (le robot croyait être sur un autre site et cherchait l'onglet). Corrigé.
- Logo du robot dans l'application = icône installée.

### 1.4.13
- Turbo : ordre de touche du lien Instagram (noeud, centre du texte, icone, points voisins) ; texte HUD fidele ; echantillon dans le Journal si le lien est introuvable.
- Vérifier jamais pressé sans visite réelle d Instagram depuis Commencer.
- Bug J aime : « J aime déjà » n etait pas reconnu comme deja aime -> le bot re-cliquait (unlike). Corrige.
- Turbo : plus de pincement preventif a chaque changement de page ; réveil de la page si « Sans réaction ».

### 1.4.15
- Corrige la boucle « Réveil de la page » (le swipe relançait Sans réaction) ; réveil par appui neutre sur la fenêtre Vérifier.

### 1.4.16
- Turbo : tant que la fenetre de la tache est ouverte (Commencer touche) le robot ne fait plus defiler la liste ; il reveille Chrome par un appui neutre puis relit.

### 1.5.0
- Interface alignée sur AfreeBot : cartes à coins coupés, bouton POWER animé, engrenage Paramètres en bas à gauche, police condensée.
- Panneau de mouvement + bouton ■ réunis en UN bloc flottant déplaçable (glisser) ; position mémorisée ; il s'écarte seul s'il gêne un appui.
- Curseur « souris » : une flèche glisse vers chaque appui du robot et « clique » (désactivable dans Paramètres).
- HUD plus réactif (rafraîchi toutes les 120 ms, « Tâche suivante… » affiché au moment du clic).

### 1.5.1
- Curseur souris : il suit maintenant TOUS les appuis (les appuis simples n'avaient pas de position -> il restait au centre) et les clics d'accessibilité.
- ■ ARRÊT, II pause/▶ reprise et ×N vitesse (Prudent, Normal, Rapide, Turbo, Ultra Pro, en direct) sont DANS le panneau.

### 1.5.2
- « Commencer » : appui sur la partie gauche du bouton (un 2e appui tardif ne tombe plus sur « Le lien ne marche pas » / « Annuler »).
- Lien Instagram (Turbo) : hauteur d'appui calée sur la ligne « lien + Copier » ; plus d'appui sur « Ouvre la publication et like-la depuis… ».
- Après « Vérifier » : réveil précoce de Chrome (3 appuis neutres max) pour lire « Tâche suivante » sans attendre 8 s.

## v1.7.0 (base 1.5.2 + licence + fonctions 1.6.x, comportement 1.5.2 conserve)
Reconstruit a partir de la 1.5.2 (la version qui marchait) + la licence (1.6.0). Les fonctions ajoutees en 1.6.1-1.6.4 sont reprises
mais **ne se declenchent que sur leurs propres ecrans** ; ailleurs le robot se comporte comme en 1.5.2.

Reprises : preuve par capture d'ecran (+ selecteur de photos), commentaires Instagram (OPT-IN : liste vide par defaut, comme en 1.5.2 les taches « Commenter »
sont ignorees tant qu'aucun commentaire n'est saisi dans Reglages), PR.SOCIAL « Ouvrir l'autre tache » / « deja prise », attente calme sur « Aucune tache »,
dump automatique + notifications + mode test + statistiques.

Non repris (ils modifiaient le comportement de base) : filtre « autre reseau » (TikTok/YouTube...) sur les lignes, barre d'onglets Chrome du bas, ordre du clic « Tache suivante ».

Corrections :
- PR.SOCIAL : une ligne « Commentaire sur Instagram » visible dans la LISTE etait prise pour une fenetre de tache -> le robot attendait « chargement de la fenetre » sans jamais ouvrir de tache. Corrige (seuls les textes propres a la fenetre comptent).
- L'application memorisee ne peut plus etre l'ecran d'accueil du telephone (« Lanceur d'applications ») : elle est effacee et re-detectee.
- Compteur : une tache n'est comptee qu'une fois par ecran « C'est note » ; `nextSeenAt` remis a zero a chaque nouvelle tache.
- Jeton public (promo) : accepte par TurboBot seulement s'il expire dans les 31 jours (aucun effet tant que l'Admin n'en emet pas).

## v1.7.1
- Page vide (« Aucune tâche ») : si un bouton « Actualiser / Rafraîchir / Recharger » est visible, il est touché (au plus toutes les 20 s) ; sinon tirer pour actualiser toutes les 2 min.

## v1.7.2
- Fusion 1.7.1 + correctifs : PR.SOCIAL comment (fenetre seulement), Turbo/PR autres reseaux ignores (detection stricte « sur TikTok »), bouton « Tache suivante » jamais saute, compteur une fois par ecran, barre Chrome en bas, defilement fenetre preuve.

## v1.7.3
- Bouton « Charger 35 commentaires anglais (modèle) » dans Réglages (liste vide par défaut : les tâches Commenter restent ignorées tant que vous ne chargez rien).
- tests/run-rules-tests.sh : 52 vérifications de reconnaissance des écrans relevés sur vos captures.

## v1.8.0
- **Plus de recherche du site dans les onglets Chrome** : le robot ne touche plus jamais le bouton des onglets (carre avec le nombre d'onglets). Si la liste des onglets est ouverte, simple Retour ; si Chrome est sur une autre page, le robot attend que la page Tâches soit ouverte.
- **Limite de tâches par jour = 0 (illimité) par défaut** (une seule remise à zéro automatique de l'ancienne valeur au premier lancement).
- **Fond d'écran** de l'application + icônes des boutons TURBO et PR.SOCIAL (vos images) ; icônes génériques (message / envoyer) sur les boutons WhatsApp et Telegram (res/drawable/ic_chat.xml, ic_send.xml : remplaçables par vos propres fichiers).
- **Plus d'appui à coordonnées fixes pour réveiller Chrome** (0,5 x 0,69 de l'écran tombait sur « Le lien ne marche pas » selon le téléphone) : réveil par focus d'accessibilité + appui sur un TEXTE non cliquable lu dans l'arbre, sinon petit défilement.
- Appui au **bord gauche** des gros boutons « Commencer », « Vérifier » et « Tâche suivante ».
- Lien Instagram : clic d'accessibilité (sans coordonnée) avant les points d'appui ; la fin du lien ne dépasse plus jamais le noeud lu.
- Curseur : au repos il se gare au **bord droit** de l'écran, à la hauteur du dernier appui.

## v1.10.14 (correctifs demandés, rien d'autre touché)
- **Plus jamais de clic « Quitter » (croix X) sur une tâche déjà prise** : elle restait « En cours » et le bandeau « Continuer » la rouvrait en boucle. Désormais : « Annuler la tâche » puis « Oui, l'annuler ». Si le bouton n'est pas visible, le robot fait défiler la fenêtre (bas puis haut), actualise la page toutes les 40 tentatives, et recommence ; il ne ferme jamais la fenêtre d'une tâche en cours. `closeSheet` refuse maintenant de fermer une fenêtre qui montre « Annuler la tâche », une capture à joindre, « Vérifier » ou « Recommencer ».
- **« DÉBUT » n'est plus pris pour le bouton Commencer** : c'est l'en-tête d'un champ de la fenêtre. Le robot le retapait sur une tâche déjà « En cours » (« Nouvel appui (4) : DÉBUT »), n'arrivait jamais à l'étape « Ajouter une capture d'écran », puis fermait avec la croix. Seuls « Commencer » et « Début · prix » sont des boutons (repli : un élément cliquable « Début » seul, uniquement si aucun autre bouton de tâche n'est visible).
- « Annuler cette tâche » est reconnu comme bouton (en plus de « Annuler la tâche ») ; le titre de confirmation « Annuler cette tâche ? » n'est jamais touché.
- **Plus d'impasse** : fenêtre de tâche sans action possible depuis 25 s → annulation ; erreurs internes → remise à zéro de la tâche (arrêt seulement après 6 reprises) ; gestes sans réponse → pause 6 s puis réessai (arrêt après 4 séries) ; retour impossible vers le site → pause 60 s puis nouveaux essais ; capture : « retour sans capture » limité à 2 fois puis annulation de la tâche.
- Toute tâche annulée est ajoutée à la liste des tâches ignorées pour ne pas être reprise aussitôt.
- Arrêts volontaires conservés : bouton ARRÊT, limite par jour, licence, et Instagram « action limitée » (protège le compte).

## v1.10.15 (correctifs demandés, rien d'autre touché ; version sans clé, licence inchangée)
- **J'aime TikTok** : le robot n'attend plus que la VIDÉO s'affiche (3,5 s d'attente supprimées) : dès que le cœur est lu, il agit. Cœur **blanc** (pas encore aimé) → un seul appui, puis retour à la vérification. Cœur **rouge** (déjà aimé : « Retirer le J'aime », nœud sélectionné/coché ou description d'état) → **aucun appui** (il retirerait le J'aime), retour direct à la vérification. Le Journal écrit « cœur lu … ROUGE / BLANC » (avec sel/coché/état) pour diagnostic.
- **Capture d'écran (TurboAbonnes et PR.SOCIAL)** : dès que le sélecteur de photos (galerie) est ouvert, le bloc flottant (■ ARRÊT, pause, vitesse) est masqué ; l'appui sur « OK » ne peut plus tomber sur ARRÊT. Il revient dès que le sélecteur est fermé.
- Tâches inconnues : règle déjà en place (v1.10.9) et vérifiée, non modifiée : jamais ouvertes depuis la liste ; fenêtre ouverte avant « Commencer » → fermée (X) ; « Commencer » déjà touché → « Annuler la tâche » puis « Oui, l'annuler ».

## v1.10.16 (correctifs demandés, rien d'autre touché ; version sans clé)
- **J'aime TikTok / TikTok Lite : lecture de la COULEUR du cœur** (TikTok n'écrit pas « aimé / pas aimé ») : capture d'écran de l'accessibilité (Android 11+, `canTakeScreenshot`), lecture des pixels du cœur. Le robot appuie sur le cœur ; si 1,2 s après il est ROUGE → J'aime confirmé, retour à la vérification ; s'il est encore BLANC (positivement reconnu) → nouvel appui (3 appuis au plus) ; cœur déjà rouge avant l'appui → aucun appui. Sans Android 11 ou si la capture est refusée : un seul appui, comme avant. Le Journal écrit « couleur du cœur : rouge x % · blanc y % ».
  Après l'installation : si le Journal indique « capture de couleur refusée (code 2) », désactiver puis réactiver une fois le service d'accessibilité TurboBot.
- **Menu du bloc flottant (bouton ≡)** : puces Instagram / TikTok / X (PR.SOCIAL) ou Facebook (TurboAbonnes) / Abonnement / J'aime, toutes cochées ; toucher une puce la décoche (elle devient grise) ou la recoche. Au moins un réseau et un type restent cochés. Effet immédiat : les lignes décochées ne sont jamais ouvertes.
- **Bloc flottant plus compact** (marges et textes d'état réduits) ; tous les boutons gardent leur taille.

## v1.10.24 (correctifs demandés, rien d'autre touché ; version sans clé, licence inchangée)
- **Facebook : fenêtre « Paramètres de suivi » / « Dans votre fil »** (Fil, Contenu, Reels, Vidéo en direct, « Ne plus suivre ») : elle n'existe que pour un profil DÉJÀ suivi (souvent ouverte par un 2e appui sur « Suivi(e) »). Avant, le robot l'attendait 45 s puis annulait la tâche. Maintenant : suivi considéré acquis, fenêtre fermée par Retour (jusqu'à 5 fois), RIEN touché dedans (ni « Ne plus suivre », ni « Favoris »), puis capture du profil.
- Après « Suivre », le robot attend 6 s (au lieu de 3,5 s) avant de retoucher le bouton, pour ne pas appuyer une 2e fois sur « Suivi(e) ».
- **Sécurité** : tout texte de désabonnement (« Ne plus suivre », « Unfollow », « Se désabonner ») est refusé par `click()`, quel que soit l'écran.
- **« Ouvrir avec » (Facebook / Facebook Lite)** : « Se souvenir de mon choix » est coché D'ABORD (une seule fois), puis le PREMIER « Facebook » est choisi. Variante Android « pur » (boutons « Toujours » / « Une seule fois » après le choix) : le robot touche « Toujours » (3 fois au plus).
- Vérifié sans changement : plus de tâche → onglet Portefeuille/Accueil/Profil quelques secondes, retour à « Tâches », puis défilement vers le bas jusqu'à la fin, page suivante, remontée.

## v1.10.25 (apparence demandée, rien d'autre touché)
- Interface de l'application en style « gamer » façon Opera GX : fond noir, panneaux gris très sombres à coins coupés, accent rouge néon #FA1E4E (lueur rouge sur le titre, interrupteurs, boutons, bordures), texte blanc cassé. Les couleurs viennent de `res/values/colors.xml` ; le bloc flottant (HUD or/noir) et la logique du robot ne changent pas.

## v1.10.26 (demandé, rien d'autre touché)
- **« Commenter sur X »** : le bloc flottant est masqué dès le toucher de « Répondre » et reste masqué (toast « Voir le post », ouverture de ma réponse, capture d'écran) jusqu'au retour sur PR.SOCIAL ; il revient alors tout seul. Sécurité : jamais masqué plus de 2 minutes, pour que le bouton ARRÊT reste atteignable.
- **Réseaux et types de tâches** : à la mise à jour, tout est recoché une seule fois (Instagram, TikTok, X, Facebook ; abonnement, J'aime, commentaire X). Ensuite vos décochages sont conservés comme avant.

## v1.10.27 (demandé, rien d'autre touché)
- **« Commenter sur X » : « Post non envoyé · Vous l'avez déjà dit »** = ma réponse existe déjà : le robot rouvre la publication X (une fois) et retrouve MA réponse (texte identique ; jamais une autre réponse de mon compte au texte différent), puis capture avec le bloc flottant masqué. Il mémorise le @compte X du robot pour reconnaître sa réponse parmi plusieurs.
- **Haut de la page du site (PR.SOCIAL et TurboAbonnes)** : plus aucun appui sur les icônes du haut (solde « $0,13 », classement, aide, messages...) : refus dans `click`, `clickWeb` et `tap`. Les deux appuis « zone sombre » en haut de page (qui pouvaient toucher ces icônes ou le bloc flottant) sont remplacés par le bouton Retour.

## v1.10.28
- Le sélecteur de photos (galerie) n'est jamais traité comme « page du site » : son bouton « OK » en haut à droite reste touchable malgré l'interdiction des appuis en haut de la page du site (v1.10.27).

## v1.10.29
- **Ne pas déranger pendant le robot** (réglage « Outils », activé par défaut) : alarmes seules tant que le robot tourne, plus de bannières de notification dans les captures. N'agit qu'avec l'autorisation Android « Ne pas déranger » (demandée une fois) ; ne touche jamais un mode choisi par l'utilisateur ; rétabli à l'arrêt (et au prochain démarrage du service si arrêt brutal).
- **Batterie** : le bouton indique l'état (« arrière-plan autorisé ✓ » ou « à faire »).
- **Lisibilité** : textes plus clairs (blanc / gris clair), plus de voile « délavé » en bas des écrans défilants ; le **code appareil** est en blanc et se copie d'un appui (ou appui long pour sélectionner ; bouton « Copier mon code appareil » inchangé).

## v1.10.30
- **PR.SOCIAL : puces de réseau** (Tous / Instagram / TikTok / X, en haut de la liste) : si UN SEUL réseau est coché dans l'appli, le robot touche sa puce une fois (la liste ne montre que ce réseau). Avec plusieurs réseaux cochés il ne touche à rien (liste « Tous », comme avant) ; si une puce avait été touchée avant, il remet « Tous ». Puce reconnue par son texte uniquement ; 3 essais au plus par 10 min ; introuvable = aucune action.

## v1.10.31 (demandé, rien d'autre touché)
- **« Vérifier » seulement si le suivi / le J'aime est vraiment fait.** Avant : après quelques appuis sans changement visible (Instagram ~3 s, TikTok 2,5 s, Facebook), le robot revenait vérifier et la tâche était refusée. Maintenant : Instagram attend 6 s (Suivre) ou 4,5 s (J'aime) après chaque appui, 2 appuis au plus ; TikTok attend 7 s (« Abonné(e) » ou « Message » doit apparaître), 2 appuis au plus ; Facebook : 3 essais. Si « Suivre » / le cœur est toujours là, la tâche est **annulée** (« Annuler la tâche »), sans vérification. Si le bouton a disparu (état inconnu), le site décide comme avant.
- TikTok : cible jamais ouverte (fil « Pour toi » 2 fois) : tâche annulée au lieu de vérifier.
- **PR.SOCIAL : retour dans la PWA, jamais dans Chrome.** La PWA est retrouvée par son nom sans tenir compte de la ponctuation (« PR.SOCIAL », « PR Social », « PR.SOCIAL — Tâches »…) ; si elle est installée, elle est utilisée pour tous les retours (sauf si le navigateur a été choisi à la main dans l'appli), et le robot ne mémorise plus Chrome à sa place.

## v1.10.37
- **Aucun compte codé en dur** : le @compte X est lu dans la colonne COMPTE de la fenêtre de CHAQUE tâche (chaque utilisateur a le sien) ; il n'est plus gardé d'une tâche à l'autre.

## v1.10.36 (« Commenter sur X » : relecture du code, risques supprimés)
- **Ma réponse parmi des réponses identiques.** PR.SOCIAL donne le MÊME texte à plusieurs comptes : le robot lit le @compte de la tâche (colonne COMPTE de la fenêtre) et choisit, dans le fil, la réponse dont le @compte est le sien ; celles d'autres comptes sont ignorées 10 s (ensuite, la première est prise comme avant).
- **Ouverture de ma réponse sans toucher un #hashtag.** Avant : appui au milieu du texte (pouvait tomber sur #TextorLixo…). Maintenant : clic sur la cellule (ancêtre cliquable), sinon appui au début de la 1re ligne. Si la page ne s'ouvre pas en 3,5 s : un 2e essai, puis capture quand même.
- **Page de ma réponse** : le bouton « Booster » (seulement sur MES publications) est attendu jusqu'à 3 s ; sans lui la capture se fait quand même (journal : « propriétaire non confirmé »). L'horodatage accepte aussi « 20:55 • 18 déc. 26 • 1,6 k vues ».
- **Lecture du commentaire** : si l'ordre de lecture ne donne rien (structure PR.SOCIAL différente), retour à la lecture par position, comme avant la 1.10.35.
- Plus de mémorisation d'un « compte » lu dans le texte du commentaire (une @mention du commentaire était prise pour mon compte).

## v1.10.35 (« Commenter sur X » : bon texte, capture de MA réponse)
- **Bon commentaire, toujours.** Avant : à l'ouverture de la fenêtre (encore en mouvement) le robot lisait parfois un texte de la page derrière (« Rémunération plus élevée 7 tâches jusqu'à… ») ; le collage donnait le bon texte mais ne ressemblait pas à la lecture, donc le robot TAPAIT le mauvais texte. Maintenant : le robot attend que la fenêtre ne bouge plus, lit le texte **entre « Copiez le commentaire » et « Publiez-le exactement… » dans l'ordre de lecture** (jamais la page derrière), le relit une 2e fois (identique), et si le collage diffère mais correspond à un texte du cadre, c'est le collage qui est gardé. Le presse-papiers est marqué avant « copier » : si le collage rend le marqueur, la copie n'a pas abouti (journal).
- **Capture de MA réponse.** La page « Post » de la réponse n'expose pas son texte : le robot cherchait 30 s puis abandonnait. Maintenant il la reconnaît par l'**horodatage** « 20:55 • 18 déc. 26 » égal à l'heure de maintenant (±8 min) : attend 1 s, **capture (bloc flottant masqué)**, retour sur PR.SOCIAL, « Ajouter une capture d'écran », photo de la galerie, « OK », vérification.
- **Reprise d'une tâche X** : l'ancien état (texte lu, « copier » déjà fait, réponse déjà touchée…) est remis à zéro.
- Tests : RulesFlow +10 (horodatage).

## v1.10.34 (demandé, capture / preuve non touchées)
- **Panneau flottant : petit carré par défaut.** Il montre UNE seule action à la fois (TÂCHE, COMMENCER, LIEN, VÉRIFIER ou SUIVANTE, ou « PAUSE »), le compteur de tâches et le bouton pause. Le bouton **AFFICHER** ouvre le grand panneau (toutes les étapes, menu ≡, vitesse, **ARRÊT**) ; **RÉDUIRE** le remet en petit carré. Le choix est mémorisé. Le carré se déplace au doigt comme avant ; par défaut il est en haut à droite (il ne couvre plus la barre du bas).
- **PR.SOCIAL : « Aucune capture d'écran n'est nécessaire ».** Quand la fiche le dit elle-même, le robot ne passe plus jamais par la preuve par capture (ni capture, ni recherche de « Envoyer pour vérification ») : il suit Instagram puis touche « Vérifier mon abonnement » / « Revérifier ». Les tâches qui EXIGENT une capture (fiche « Ajoutez une capture d'écran… ») ne sont pas concernées.
- **PR.SOCIAL : liste reconnue sans son entête.** Quand l'entête (Type / Tri) est défilé hors écran, « 1–10 sur 65 » en bas de la liste suffit : plus de boucle « onglet Tâches introuvable » ; l'actualisation « aucune tâche utilisable visible » marche aussi. Et si l'onglet reste introuvable (12 essais), le robot parcourt la page au lieu de boucler.
- Tests : RulesFlow 186/0, Licence 73/0, ProductBinding 27/0, LicenseCodec 98/0.

## v1.10.33 (demandé, capture / preuve non touchées)
- **TurboAbonnes : plus de boucle sur l'onglet « Tâches ».** Avec le bandeau « Limite horaire atteinte… » la liste n'était plus reconnue : le robot touchait « Tâches » sans fin (essai 15, 30…) sans jamais défiler. Maintenant : la page est reconnue aussi par ses autres éléments (bandeau « Limite horaire », « Touche pour en profiter », « N tâches », cartes « aujourd'hui » + « ouvertes »), et après 6 essais d'onglet sans reconnaître la liste, le robot la PARCOURT quand même (pendant 90 s), puis reprend l'ouverture de la page Tâches.
- **Méthode quand il n'y a plus de tâche connue** : grand défilement vers le bas jusqu'au bout, puis REMONTÉE de la liste (10 grands défilements), puis un autre onglet (Portefeuille, Accueil, Profil…), retour à « Tâches » (la page est rechargée), puis nouveau défilement. Avant, le passage par Portefeuille se faisait avant la remontée.
- **PR.SOCIAL** : même plafond de 6 essais d'onglet et même ordre (bas, haut, autre onglet, retour). Aucune autre règle modifiée.
- Tests : RulesFlow 183/0 (6 nouveaux), Licence 73/0, ProductBinding 27/0, LicenseCodec 98/0.

## v1.10.32 (demandé, rien d'autre touché)
- **Instagram : « Suivre » avant « S'abonner ».** Sur un profil de créateur, la ligne de boutons montre « Suivre » (bleu), « Envoyer un message » et « S'abonner » (gris : ABONNEMENT PAYANT). Le robot touchait parfois « S'abonner » (page « Abonnement à… », erreur Google Play « Code d'erreur : 4 »). Maintenant : si « Suivre » est sur la même ligne, « S'abonner » est ignoré ; sur un profil ordinaire sans « Suivre » (Instagram en français : « S'abonner » = suivre), le comportement est inchangé.
- **Récupération** : si la page d'abonnement payant (ou son erreur) s'ouvre quand même : « OK » sur l'erreur, sinon Retour, retour au profil, « S'abonner » n'est plus jamais touché sur ce profil, puis « Suivre », puis retour vers PR.SOCIAL / TurboAbonnes. 6 essais de retour au plus, ensuite la tâche est annulée.
- **Code appareil** : le bouton « Copier mon code appareil » (déjà présent depuis la 1.10.29) est maintenant juste sous le code, au lieu de tout en bas de la carte Licence.
