# Test and validation status — 0.3.0


## 0.3.1 — vérifications réellement exécutées

Environnement : `kotlinc` 2.1.21, JUnit 4.13.2, JDK 21, Python 3.12. Pas de SDK Android, pas de Gradle, pas d'appareil.

| Vérification | Résultat |
|---|---|
| Compilation du module `localintent` (production + tests) avec `kotlinc` | Réussie, sans erreur |
| 64 tests JUnit (`StrictJsonTest`, `ProposalGateTest`, `LocalModelTest`, `ContractSyncTest`) | 64 / 64 réussis |
| Contrôle de mutation : 8 garde-fous cassés volontairement (source non fiable, contact inconnu, référence périmée, seuil de confiance, clés dupliquées, clés en trop, heure d'alarme, comptage Unicode) | 8 / 8 détectés par au moins un test |
| Gate de référence Python : 15 tests et scorer d'évaluation | Réussis |
| Syntaxe YAML des workflows, extraction de version et de notes du CHANGELOG | Vérifiées en local |

Limites de ces résultats :
- Ils prouvent la logique du gate, pas le comportement Android. `LocalIntentAssets.kt`, `GateRiskMapping.kt` (compilé ici avec un substitut de `RiskCategory`) et tout le code lié à SQLCipher n'ont pas été compilés par le vrai toolchain.
- Le jeu d'évaluation (32 cas) valide le harnais avec des sorties idéales ; il ne mesure pas le modèle.
- La grammaire GBNF n'a pas été chargée par llama.cpp.

## Ajouté dans cette version (natif et bootstrap)

Exécuté avec `kotlinc` 2.1.21 et JUnit 4.13.2 : **94 tests réussis** (64 `localintent` + 30 bootstrap, téléchargement et ChatML).

- Pont JNI `llama_bridge.cpp` vérifié par `g++ -fsyntax-only -Wall -Wextra` contre les en-têtes exacts de llama.cpp `b6000` : aucun avertissement.
- Mutations : http accepté, somme de contrôle ignorée, connectivité ignorée, clé affichée dans `toString`, https non exigé, balises ChatML supprimées → 6 détectées ; le test http vérifie maintenant le motif exact du refus.

Non exécuté : la compilation native Android (NDK + CMake), le chargement d'un modèle, et tout écran (Compose).

## À exécuter avant de publier

1. `./gradlew testDebugUnitTest lintDebug lintRelease assembleDebug assembleRelease` : jamais lancé sur ce projet.
2. Démarrer la version **release** (minifiée par R8) sur un appareil : ouverture de `chat.db`, envoi d'un message.
3. Migration depuis une installation 0.3.0 avec une base réelle : lignes conservées, durée (journal `ChatDb`), recherche FTS4 ensuite.
4. Tapjacking : un bouton recouvert par une fenêtre ne réagit pas.
5. Deux SHA d'actions GitHub (`checkout`, `setup-java`) à confirmer avant le premier run.

## Completed static checks

- Parsed all 54 XML resources and the Android manifest successfully.
- Checked all 296 production Kotlin package declarations against their source directories (no mismatches).
- Checked the 24 manifest components: all app-owned components resolve to Kotlin source; AndroidX `FileProvider` is supplied by the AndroidX dependency.
- Confirmed application ID and namespace remain `com.homoauctus.alterego.hh` and app version is `0.3.0`.
- Confirmed `LICENSE` and `THIRD_PARTY_NOTICES.md` are present.
- Compiled the pure Kotlin `AtomicFileWriter` and `ToolPerformanceTracker` with the locally available Kotlin compiler; both also passed small smoke checks for atomic replacement and performance aggregation.
- Type-checked the new security-policy, audit and mission-journal source files against temporary Android/serialization API stubs plus the local coroutines library. This is a syntax/type check only, not a substitute for Android Gradle compilation.

## Not completed

The command `./gradlew :app:testDebugUnitTest --no-daemon` was attempted. It failed before Gradle could start because DNS resolution for `services.gradle.org` failed while fetching Gradle 9.9.3. The Android SDK is also not installed in this environment.

Consequently:

- The Android app has not been compiled here.
- The new unit tests have not been executed here.
- No APK has been generated or installed on a phone.
- Accessibility, overlay, OEM battery behaviour, voice, OAuth and real-device permission flows still require device QA.

Do not treat this source archive as a verified release APK until those checks pass.

## Port HH — état de préparation (Unreleased)

### Vérifié statiquement (sans SDK Android)

- Diff contre le 0.3.0 d'origine : 6 fichiers modifiés et 1 fichier ajouté (`DbPassphrase.kt`). Le schéma SQL (`ChatDbSchema.kt`) n'est pas modifié.
- `ChatDb` et `DbPassphrase` ne sont importés par aucun test unitaire. Aucun test source n'importe `android.database` : le changement de pilote ne casse donc pas la compilation des tests.
- Les tests de schéma et de requêtes utilisent sqlite-jdbc (`JdbcSqlPort`) sur le même SQL : ils restent valables pour la logique, pas pour le pilote SQLCipher.
- Diff ciblé `Controls.kt` / `CardViews.kt` : `QA/diff_controls_cardviews.diff`.
- Sauvegarde Android : `android:allowBackup="false"`. La passphrase scellée ne peut donc pas être restaurée sans sa clé Keystore.
- Workflows CI : `ci.yml` et `dependabot.yml` ajoutés ; `release.yml` et `release-check.yml` volontairement absents (pas de certificat de signature ALTEREGO défini).

### Non vérifié (à exécuter)

- `./gradlew testDebugUnitTest lintDebug lintRelease assembleDebug` : jamais exécuté sur ce portage.
- Deux SHA d'actions GitHub (`actions/checkout`, `actions/setup-java`) repris d'un autre projet : non vérifiés (requête de contrôle en erreur 403). À confirmer avant le premier run.
- Migration `chat.db` clair → SQLCipher : à tester sur appareil, avec une base de taille réelle.
- Mesure du temps de migration au démarrage (`AppGraph.init` appelle `ChatDb.get` sur le thread principal).
- Disponibilité FTS4 dans SQLCipher 4.6.1 sur l'appareil cible (le schéma l'utilise).
- Protection tapjacking : vérifier qu'un bouton recouvert par une fenêtre ne réagit pas au tap.

### Critère de sortie

Le portage est considéré prêt à release quand la CI est verte (unit + lint + debug), que la migration est validée sur un appareil réel avec une base existante, et que le tapjacking est testé manuellement.
