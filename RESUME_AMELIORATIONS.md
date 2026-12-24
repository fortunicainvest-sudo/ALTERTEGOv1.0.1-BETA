# Résumé — ALTEREGO HH Android 0.3.1

## Contenu de la fusion

**Base : projet 0.3.1-prep** (port HH : `chat.db` chiffré SQLCipher, migration, anti-tapjacking, CI, hygiène du dépôt).

**Ajouté depuis le pack OpenPhoneUse v2**
- Module Kotlin `localintent` : parseur JSON strict, validateur du contrat v2, gate de décision, prompt, pipeline, vérificateur SHA-256 du modèle.
- Contrat (schéma JSON v2) et grammaire GBNF embarqués en assets, source unique pour le Kotlin et les outils Python.
- `tools/openphoneuse` : gate de référence Python, 32 cas d'évaluation FR/EN/KO, scorer.

**Ajouté pour la release**
- Version 0.3.1 (code 3), CHANGELOG daté, workflow `release.yml` (APK signé, brouillon de release, vérification du certificat et de la version), `docs/RELEASE.md`.
- Règles R8 pour SQLCipher (sans elles, la version release peut planter alors que le debug fonctionne).
- Journal de durée de migration (étiquette `ChatDb`) et reprise après interruption entre les deux renommages de la migration.
- `.gitignore` bloque `*.gguf` ; la CI refuse tout fichier sensible ou trop gros suivi par Git.

## Ce qui a été exécuté
- Module `localintent` compilé avec `kotlinc` 2.1.21 : 64 tests JUnit sur 64 réussis.
- Contrôle de mutation : 8 garde-fous cassés volontairement, 8 détectés.
- Gate Python de référence : 15 tests réussis ; syntaxe YAML des workflows et logique shell de la release validées.

## Ce qui n'a PAS été exécuté
- Build Gradle, lint, build release R8 : pas de SDK Android ici.
- Migration de la base, démarrage à froid, FTS4 sous SQLCipher, anti-tapjacking : à tester sur appareil.
- Deux SHA d'actions GitHub (`checkout`, `setup-java`) non confirmés.
- Aucun runtime d'inférence ni poids de modèle ; `LocalIntentPipeline` n'est pas appelé par l'agent.

## Ordre conseillé
1. `./gradlew testDebugUnitTest assembleDebug` dans Android Studio, corriger ce que Gradle signale.
2. `assembleRelease` et démarrage de l'APK release sur un appareil.
3. Tests appareil de `TEST_STATUS.md`.
4. Secrets GitHub puis workflow Release en mode `check_only` (voir `docs/RELEASE.md`).
