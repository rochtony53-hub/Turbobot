# TurboBot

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
