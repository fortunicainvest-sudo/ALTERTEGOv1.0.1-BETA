# Cahier des charges — ALTEREGO HH Android, version 0.3.1

Statut : version fusionnée (port HH + module `localintent`), prête pour build et validation sur appareil.

## 1. Objet

Consolider le projet ALTEREGO HH Android (0.3.0) après l'intégration du chiffrement SQLCipher de `chat.db`, de la migration d'une base existante, et de la protection anti-tapjacking issus de la base HH, pour le rendre :

- compilable et testable par CI, sans dépendance à un poste particulier ;
- sans fichier local, clé ou archive superflue dans le dépôt ;
- prêt pour une release signée par la clé ALTEREGO (et non celle de HH).

## 2. Périmètre

Inclus : `DbPassphrase`, `ChatDb` (SQLCipher et migration), imports SQLCipher de quatre stores, `rejectTouchesWhenObscured` sur les boutons de confirmation, CI GitHub Actions, Dependabot, hygiène du dépôt.

Exclus : tout code de release et de signature (à définir séparément), tests instrumentés sur émulateur (phase 2), refonte du démarrage de l'application (voir exigence E6).

## 3. Exigences

| ID | Exigence | Critère d'acceptation |
|---|---|---|
| E1 | `chat.db` est chiffré au repos. | Le fichier ne commence pas par l'en-tête `SQLite format 3` sur un appareil après une première exécution. |
| E2 | La passphrase n'est jamais en clair. | Elle est stockée scellée (Keystore AES-GCM) ; aucune occurrence dans les logs ni les exports. |
| E3 | Une base existante est migrée sans perte. | Sur une base 0.3.0 de test : même nombre de lignes par table après migration ; `user_version` identique ; original conservé jusqu'au remplacement. |
| E4 | Une passphrase illisible ne fait pas perdre de données. | Le message d'erreur est explicite ; aucune nouvelle passphrase n'est générée à la place de l'ancienne. |
| E5 | Les boutons Autoriser / Refuser d'une carte Confirm ne réagissent pas quand une fenêtre les recouvre. | Test manuel avec une fenêtre superposée : aucun appel `onAnswer`. |
| E6 | La migration ne bloque pas visiblement le démarrage. | Mesure sur appareil de référence : temps de `ChatDb.get` au démarrage < 2 s pour une base de 50 Mo. Au-delà : déplacer la migration hors du thread principal avec un état de chargement. |
| E7 | La CI est verte sur chaque PR. | `testDebugUnitTest`, `lintDebug`, `lintRelease`, `assembleDebug` passent. |
| E8 | Aucun fichier sensible n'est suivi par Git. | Le job CI échoue si `local.properties`, `keystore.properties`, `*.jks`, `*.keystore`, `*.apk` ou `.env` sont suivis. |
| E9 | Le dépôt ne contient pas d'archive historique. | Pas de dossier `history/` ; `FILE_MANIFEST.txt` cohérent. |
| E10 | Les actions GitHub sont épinglées par SHA et vérifiées. | Chaque SHA est confirmé par l'API GitHub avant le premier run ; Dependabot ouvre les mises à jour. |

## 4. Exigences non fonctionnelles

- Sécurité : aucune donnée de conversation en clair ; `android:allowBackup="false"` conservé.
- Compatibilité : `minSdk 30`, `targetSdk 36`, `compileSdk 37`. SQLCipher 4.6.1 et sqlite-ktx 2.4.0.
- Performance : voir E6.
- Maintenabilité : le schéma SQL (`ChatDbSchema`) ne doit pas changer dans ce cycle, pour que les tests JDBC restent valables.

## 5. Plan de validation

1. **Unitaire (CI)** : suite `app/src/test`. Les tests de schéma et de requêtes couvrent la logique SQL via sqlite-jdbc.
2. **Lint (CI)** : `lintDebug` et `lintRelease`.
3. **Appareil (manuel, avant release)** :
   - installation neuve : chat fonctionnel, `chat.db` chiffré ;
   - mise à jour depuis 0.3.0 avec une base réelle : migration (E3), temps mesuré (E6) ;
   - tapjacking (E5) ;
   - FTS4 : recherche dans les messages et la mémoire après migration ;
   - redémarrage après suppression du Keystore (simulation) : message d'erreur explicite (E4).
4. **Matrice** : au moins deux versions Android (dont une 14+ et une 16+) et un appareil d'OEM différent.

## 6. CI/CD

- `ci.yml` : build, tests, lint, garde-fou sur les fichiers sensibles.
- `dependabot.yml` : Gradle et actions, hebdomadaire.
- Non inclus : workflow de release. Il devra utiliser le keystore ALTEREGO, avec son empreinte de certificat propre. Ne pas réutiliser celui de HH.

## 7. Risques et points ouverts

| Risque | Impact | Mesure |
|---|---|---|
| Migration longue au démarrage | Application lente ou ANR | E6 ; passage hors thread principal si nécessaire |
| Perte de la clé Keystore (réinstallation, changement de matériel) | Base illisible | E4 ; sauvegarde non prévue (allowBackup=false), à assumer |
| SHA d'actions non vérifiés | Supply chain | E10 avant le premier run |
| Pilote SQLCipher : FTS4 ou comportement différent | Recherche cassée | Test appareil (section 5) |
| Historique Git contenant encore les archives | Dépôt lourd | Retirer du dépôt actif (fait) ; réécriture d'historique seulement si nécessaire (git filter-repo), à décider |
| Tests instrumentés absents | Migration non couverte automatiquement | Phase 2 : émulateur en CI |

## 8. Décisions à prendre

1. Migration synchrone (actuelle) ou asynchrone : selon le résultat de E6.
2. Réécriture de l'historique Git pour retirer les archives : oui/non.
3. Calendrier et clé de signature de la première release ALTEREGO.
4. Tests instrumentés : à inclure dans la CI ou non.

## 9. Addendum 0.3.1 — fusion avec le pack OpenPhoneUse v2

| ID | Exigence | Critère d'acceptation | État |
|---|---|---|---|
| E11 | Les propositions d'un modèle local passent par un gate strict avant toute action. | Parseur strict (clés dupliquées, taille, profondeur), validation du contrat v2, source `user` obligatoire pour `send_sms` et `tap_element`, destinataire = contact connu, référence d'écran visible. | 64 tests JUnit réussis ; 8 mutations de garde-fous détectées |
| E12 | Contrat, grammaire et types Kotlin ne divergent pas. | `ContractSyncTest` compare énumérations, clés requises et ordre des clés de la grammaire. | Réussi |
| E13 | Le modèle n'est jamais chargé sans vérification d'intégrité. | `ModelFileVerifier` (SHA-256) appelé avant chargement ; poids hors dépôt (`*.gguf` ignoré, refusé par la CI). | Vérificateur testé ; appel à brancher avec le runtime |
| E14 | La version release (R8) démarre et ouvre `chat.db`. | Règles de conservation SQLCipher présentes ; démarrage de l'APK release sur appareil. | Règles ajoutées ; test appareil à faire |
| E15 | La release est reproductible et signée par la clé ALTEREGO. | `release.yml` : version lue dans Gradle, notes extraites du CHANGELOG, signature et paquet vérifiés, brouillon uniquement. | Écrit et validé syntaxiquement ; premier run à faire |

Non inclus, par choix : un runtime d'inférence (llama.cpp) et le câblage de `LocalIntentPipeline` dans la boucle de l'agent. Ils exigent une compilation native et un essai sur appareil que cet environnement ne permet pas.
