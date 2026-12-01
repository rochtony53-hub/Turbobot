# TurboBot

Robot d'accessibilité Android pour les tâches « S'abonner sur Instagram » de TurboAbonnes
(site ouvert dans le navigateur). Même principe qu'AfreeBot.

## Ce qu'il fait (boucle)
1. Touche la première tâche de la liste (montant en €), puis **Commencer**.
2. Touche l'icône ↗ à côté du lien `instagram.com/...` (ouvre Instagram).
3. Dans Instagram : touche **Suivre** (une seule fois, jamais les suggestions).
4. Revient à TurboAbonnes (lancement direct du navigateur, sinon applications récentes, sinon retour).
5. Touche **Vérifier mon abonnement**, puis **Tâche suivante**, et recommence.

## Protection du compte Instagram (réglable)
- Limite de tâches par jour (défaut 100), attente aléatoire entre tâches (8–20 s),
  pause longue toutes les 25 tâches (90–180 s).
- Arrêt immédiat si Instagram affiche « Action bloquée / Réessayer plus tard ».
- Profil indisponible ou bouton Suivre sans effet : touche « Le lien ne marche pas ».
- Bouton rond ■ flottant pour tout arrêter.

## Installation / build
GitHub Actions construit l'APK (signature stable). Voir `setup-signing.sh` (une seule fois) puis `ship-turbo.sh`.
Aucune donnée n'est envoyée : tout reste sur le téléphone.
