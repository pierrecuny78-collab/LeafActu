# 🍃 LeafActu

Lecteur d'actualités Android organisé autour du Présent, du Passé et du Futur.

## Version 2.0.0
- **Présent** : flux RSS/Atom officiels, cache affiché immédiatement puis actualisation
  en arrière-plan, erreurs visibles par source, dates parsées et tri réel,
  recherche sans accents, filtres catégorie/région, aléatoire, pagination.
- **Passé** : articles enregistrés, historique de lecture, archives du cache,
  recherche dans la bibliothèque personnelle, notes et étiquettes.
- **Futur** : sujets et sources à suivre, alertes locales opt-in lors d'une
  actualisation (aucune prévision présentée comme un fait).
- **Sources** : catalogue vérifié, ajout d'URL RSS/Atom avec test,
  activer/désactiver/retirer, statut et erreur par source.
- Lecture propre (titre, résumé du flux, source, date), partage, ouverture
  discrète chez la source. Aucun scraping, aucun contournement de paywall,
  aucun article complet copié.
- Export/import JSON en fusion sans doublons, sélecteur sans filtre strict,
  migration 1.5.0 sans perte (favoris, enregistrés, cache conservés,
  ancien format gardé récupérable).
- Cache borné (300 articles, enregistrés jamais effacés), images entières
  échantillonnées avec cache borné, mode calme, thème sombre, taille de texte,
  journal de plantage.
- Supprimé par rapport à la 1.5.0 : cartes de démonstration Passé/Futur,
  faux sélecteur de langue, écran Explorer et LeafSwipe (doublons),
  bug des favoris inversés, import destructif.

### Sources retirées/remplacées (vérification 26 décembre 2026)
- Retirées : AP News (403), Vie publique (réponse HTML), CNRS (flux test périmé).
- Remplacées : ESA → `https://www.esa.int/fr/rss/france.rss`,
  UNICEF → `https://www.unicef.org.uk/press-releases/feed/`.
- Vérifiées en direct : NASA, ScienceDaily, ESPN, NPR, ESA France, The Verge,
  Ars Technica, IGN, ONU Info, OMS, Good News Network, UNICEF UK.
- Les autres flux sont les adresses officielles connues ; l'app affiche
  l'erreur de chaque source et permet de la désactiver.

## Compilation
- JDK 17, Android SDK 35, AGP 8.7.3, Gradle 8.9, minSdk 26.
- Workflow `.github/workflows/android-debug.yml` : Debug sur push main/master
  uniquement (il ne prouve pas une branche/PR).
- Tests unitaires : `app/src/test/java/fr/leafvibe/leafactu/ActuLogicTest.kt`
  (parseur RSS/Atom, dates, sources, cache, migration, export/import, favoris).
- Installer par-dessus l'ancienne version, ne jamais désinstaller :
  les articles enregistrés vivent dans l'application.
