# Rostomusic

Lecteur de musique local pour Android (Kotlin, Jetpack Compose, Media3). Sans publicité, sans pistage. Un compte Rostomusic est demandé au lancement une fois Firebase configuré (voir « Comptes »).

## Compiler

1. Ouvrir le dossier dans Android Studio (version récente), laisser Gradle se synchroniser.
2. Brancher un téléphone Android 7 ou plus récent, puis lancer `app`.

En ligne de commande : `./gradlew assembleDebug` (ou `gradle assembleDebug`). L'APK sort dans `app/build/outputs/apk/debug/`.

## Fonctions

- Formats : MP3, AAC/M4A, FLAC, WAV, OGG, Opus ; ALAC, AIFF et WMA selon le décodeur du téléphone.
- Accueil bento, recherche (titres, artistes, albums, playlists, paroles), bibliothèque en 6 onglets avec tri, filtres et défilement alphabétique.
- Lecteur plein écran : pochette ou vinyle animé avec bras, couleur tirée de la pochette, ligne fine ou forme d'onde, gestes, badges format et débit.
- Paroles synchronisées : tags SYLT/USLT, fichiers .lrc voisins, LRC mot à mot, décalage par morceau, toucher une ligne pour y aller, éditeur avec synchronisation au tap, export .lrc, recherche LRCLIB optionnelle.
- File d'attente réordonnable, aléatoire, répétition, fondu, vitesse 0,5× à 2×, ±10 s, minuterie, marque-pages, ReplayGain.
- Égaliseur, renfort des basses, spatialisation.
- Infos complètes du morceau et édition des tags et de la pochette.
- Statistiques, playlists manuelles et automatiques, import/export M3U, sauvegarde JSON.
- Notification, écran verrouillé, Bluetooth, Android Auto, widget d'écran d'accueil.
- Compte : e-mail et mot de passe ou Google, mot de passe oublié ; déconnexion et suppression du compte dans Réglages › Compte.

## Comptes (Firebase Authentication)

Sans `app/google-services.json`, l'app compile et s'ouvre **sans compte**, comme avant. Pour activer les comptes :

1. Créer un projet sur la console Firebase (console.firebase.google.com), puis y ajouter une app Android de package `com.rostomusic.app`.
2. Ajouter les empreintes SHA-1 et SHA-256 des clés de signature (debug, et celle de `keystore.properties` pour la release) : `./gradlew signingReport`.
3. Dans Authentication › Méthode de connexion, activer « Adresse e-mail/Mot de passe » et « Google ».
4. Télécharger `google-services.json` **après** avoir activé Google (il contient alors l'identifiant client Web utilisé par « Continuer avec Google »), puis le placer dans `app/`.
5. Recompiler : l'écran de connexion s'affiche au lancement.

Avant de publier sur Google Play : une politique de confidentialité et une page web de suppression de compte (la suppression dans l'app est déjà dans Réglages › Compte).

### Vérification de l'adresse e-mail (lien Firebase)

Un compte créé avec une adresse e-mail reçoit le lien de vérification de Firebase, gratuit (forfait Spark, sans serveur). L'app reste sur l'écran « Vérifiez votre adresse e-mail » tant que le lien n'est pas ouvert ; elle revérifie au retour dans l'app et toutes les 5 secondes. Les comptes Google sont déjà vérifiés.

L'e-mail se règle dans Authentication › Modèles › « Vérification de l'adresse e-mail » : langue, nom de l'expéditeur, objet et texte.

## Structure

- `domain/` : logique pure (analyseur LRC, file d'attente, M3U), testée dans `app/src/test`.
- `data/` : base Room, réglages, scan, tags, paroles, sauvegardes, compte (`data/auth`).
- `playback/` : service Media3, effets audio, minuterie, forme d'onde.
- `core/design/` : jetons de couleur, typographie, espacements et composants.
- `ui/` : écrans.

Police Plus Jakarta Sans (OFL), icônes Lucide (ISC).
