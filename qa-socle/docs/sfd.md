# Spécifications Fonctionnelles Détaillées (SFD) — Socle QA

> **Statut du document** : version de référence du contrat fonctionnel (conçu sur coquilles typées ;
> implémentation en cours, étape 8).
> Décrit les **besoins fonctionnels** du socle tels qu'arrêtés par les décisions d'architecture
> ([decisions.md](decisions.md)) et séquencés par la [roadmap](roadmap.md). Sert de contrat
> fonctionnel pour l'implémentation (étape 8).
>
> **Convention** : chaque besoin porte un identifiant `BF-<DOMAINE>-<n>` traçable. Les points non
> encore tranchés sont marqués **⚠️ Point ouvert**.

---

## 1. Introduction

### 1.1 Objet

Ce document spécifie **ce que le socle QA doit faire** (capacités fonctionnelles exposées aux projets
de test et comportements contractuels internes), indépendamment de la manière dont c'est implémenté.
Il ne décrit pas le code ; il décrit le **contrat fonctionnel** que le code devra respecter.

### 1.2 Périmètre

Le socle est une **librairie Java** (dépendance Maven `qa-socle`) **consommée par ~17 projets de
test** automatisés. Il n'est pas une application exécutable : il est intégré et piloté par les tests
des projets consommateurs (Serenity BDD + JUnit 5, Page Object Model, **sans** Cucumber — D1/D2).

**Dans le périmètre** : synchronisation web/mobile, données de test, secrets, masquage, reporting ALM,
capture d'échec, journalisation, gestion d'erreurs, configuration, gouvernance des versions.

**Hors périmètre** : le pipeline CI Jenkins (géré par une autre équipe — D7), l'agent `qa-maintenance`
(consommateur des artefacts, spécifié à part — D9), les tests métier des projets consommateurs.

### 1.3 Acteurs

| Acteur | Rôle vis-à-vis du socle |
|---|---|
| **Auteur de test QA** | Écrit les PageObjects/tests ; hérite de `QaPageObject` ; utilise `WebSync`/`MobileSync`, `DataFiles`, `SecretManagers`/`SecretManager`. Le reporting est automatique : aucun type reporting à manipuler. |
| **Projet consommateur** (×17) | Hérite du Parent POM, dépend du jar `qa-socle` ; fournit sa configuration (`serenity.conf`). |
| **Agent `qa-maintenance`** | Consomme les artefacts d'échec `KO__…` pour la classification et l'auto-correction (D9). |
| **CI / Jenkins** (autre équipe) | Exécute les builds, récupère les artefacts, joue la non-régression (D7). |
| **Mainteneur du socle** | Publie les versions, fait évoluer l'API sous garde-fou de compatibilité. |

### 1.4 Documents de référence

- [decisions.md](decisions.md) — registre des décisions d'architecture (D1…D22, D6-bis, D16-bis, D22-bis).
- [roadmap.md](roadmap.md) — séquence de construction et statut d'avancement.
- [README](../../README.md) — convention de nommage des résultats, adoption.

### 1.5 Glossaire

- **Socle** : la librairie `qa-socle` (et son Parent POM `qa-parent`).
- **Coquille typée** : classe/interface dont les signatures sont figées mais le corps non implémenté.
- **No-leak** : aucun handle d'élément vivant (`WebElement`) n'est exposé hors du socle.
- **Masquage à la source** : un secret n'apparaît jamais en clair, sauf déballage explicite.
- **Activation native** : mécanisme déclenché par la seule présence du jar (ServiceLoader), sans code
  ni annotation côté consommateur.
- **Contrat de sortie** : format des artefacts (`KO__…`) traité comme une API versionnée.

---

## 2. Présentation générale

### 2.1 Architecture fonctionnelle

Un package par fonctionnalité sous `com.example.qa` (D15), la frontière public / interne étant portée par
les **modificateurs Java** :

- **types `public`** — **contrat** consommé par les 17 projets (interfaces, types valeur, façades,
  factories, exceptions, classe de base `QaPageObject`) ;
- **types package-private** — **implémentations et moteurs**, non destinés à l'extension : le
  compilateur interdit au consommateur de les référencer ;
- **classes `public final` chargées par ServiceLoader** (listeners, extension Jupiter, `Configurator`
  Logback) — publiques par obligation technique, jamais référencées par le consommateur.

Packages : `sync` (dont le soft-assert, D22-bis), `page`, `data`, `secret`, `reporting`, `failure`, `log`,
et la racine `com.example.qa` pour la racine d'erreurs `QaToolkitException` (domaine ERR ; ses sous-types
vivent dans leur fonctionnalité).

### 2.2 Principes directeurs (transverses)

| Principe | Énoncé | Réf. |
|---|---|---|
| **Neutralité des contrats** | Aucun type spécifique à un fournisseur (CyberArk, ALM, Appium, POI) n'apparaît dans l'API publique. | D4, D12, D13 |
| **No-leak** | Toute interaction passe par un `By` et renvoie une **valeur** ; aucun élément vivant exposé. | D3 |
| **Masquage à la source** | Les valeurs sensibles se masquent d'elles-mêmes ; le clair n'est obtenu que par appel explicite. | D12, D16-bis |
| **Erreurs unchecked** | Toute la hiérarchie d'exceptions est unchecked ; les exceptions tierces *checked* sont traduites à la frontière. | D18 |
| **Activation native** | Capture d'échec et log par défaut s'activent par présence du jar, sans code consommateur. | D16, D16-bis |
| **Configuration 100 % Serenity** | Le socle ne crée aucune couche de config maison ; il lit `serenity.conf`/properties/system props. | D19 |
| **Réutilisation** | On compose Serenity/Selenium/POI plutôt que de les réimplémenter. | D3, D14, D16 |

### 2.3 État d'avancement (rappel)

**Gel de l'API prononcé le `2026-06-24`** (fin d'étape 6) : signatures (coquilles typées) **figées** pour
`sync`, `data`, `secret`, `reporting`, `log`, `exception`, `failure`, ainsi que les **contrats de sortie
versionnés** (dossier `KO__` D8/D16, format de masquage `Secret` D12). Gel **pré-1.0.0** = marqueur
d'intention (ajustable si l'étape 8 révèle un vrai besoin, tracé) ; verrou dur japicmp à **1.0.0**
(étape 10). **Les packages des types publics ont été réorganisés par fonctionnalité le 2026-10-17** (D15) :
signatures inchangées, noms complets modifiés, toujours avant la 1.0.0. **Implémentation (étape 8) en cours** : le **masquage du type `Secret` et du DOM capturé**
(domaine MASK — champs `type=password` masqués avant écriture du dump), la **capture d'échec** (domaine
FAIL — `TestFailureManager` + capture du DOM brut `RawDomCaptureListener`) et l'**infrastructure
soft-assert** (BF-SYNC-16 — `SoftAssertions`/`SoftAssertionExtension`, package `sync`, D22-bis), le domaine
**SYNC web** (validé au navigateur le 2026-08-02) et `QaPageObject` sont **implémentés et testés** ; les autres domaines disposent de tests locaux. [Mobile](mobile.md) et [coffre](secrets.md)
restent à qualifier en conditions réelles. Le [reporting](reporting.md) est indépendant du fournisseur.

---

## 3. Besoins fonctionnels

### 3.1 Domaine SYNC — Synchronisation et interaction web/mobile

**Objectif** : exposer aux PageObjects une surface familière (proche de `WebElement`/`WebElementFacade`)
mais avec une **synchronisation intégrée à chaque méthode**, robuste aux SPA (Angular/React/Vue).
**Composants** (package `sync`) : `WebSync`, `MobileSync`, `SwipeDirection`, `SyncTimeout`,
`SyncException` (publics) ; `AbstractSyncManager`, `SyncCondition`, `SoftAssertions` (package-private).
**Réf.** : D3, D4, D15, D18.

| ID | Besoin fonctionnel |
|---|---|
| **BF-SYNC-01** | Toute action, lecture ou évaluation d'état rattachée à un élément **doit** passer par le moteur d'attente `fluentWait` ; aucune interaction directe hors de ce moteur. |
| **BF-SYNC-02** | Le moteur `fluentWait` **attend** la satisfaction d'une condition jusqu'à un **timeout**, par **polling court (~250 ms)**, en **absorbant** les exceptions transitoires de re-render (`NoSuchElementException`, `StaleElementReferenceException`, `ElementNotInteractableException`, `ElementClickInterceptedException`). |
| **BF-SYNC-03** | Le socle **doit** injecter un **flag JavaScript** dont la disparition signale un re-render en cours, et continuer à poller l'élément cible jusqu'au timeout. |
| **BF-SYNC-04** | **No-leak** : aucune méthode publique ne **doit** retourner un `WebElement`/`WebElementFacade` vivant. Tout est désigné par `By` et renvoie des valeurs immuables (chaînes, booléens, nombres, géométrie). |
| **BF-SYNC-05** | La recherche imbriquée **doit** se faire via `within(By)` qui renvoie une vue bornée aux descendants (type covariant `WebSync`/`MobileSync`), en ré-résolvant des `By` relatifs (jamais stale). |
| **BF-SYNC-06** | Le socle **doit** offrir les **actions communes** : `click`, `type(By, CharSequence…)`, `typeAndEnter`, `clear`. |
| **BF-SYNC-07** | Le socle **doit** offrir les **lectures communes** : texte (`getText`, `getTextValue`, `getValue`), métadonnées (`getTagName`, `getAttribute`, `getDomAttribute`, `getDomProperty`, `getAriaRole`, `getAccessibleName`). |
| **BF-SYNC-08** | Le socle **doit** offrir les **états booléens** (état courant, ne lèvent jamais — absent → `false`) : `isSelected`, `isEnabled`, `isDisabled`, `isVisible`, `isCurrentlyVisible`, `isClickable`, `isPresent`, `hasFocus`, `containsText`, `containsOnlyText`, `containsValue`. *(nom aligné Serenity : `isVisible`, ex-`isDisplayed`, cf. D3 maj)* |
| **BF-SYNC-09** | Le socle **doit** offrir des **assertions d'état** (`shouldBeVisible`, `shouldBePresent`, `shouldContainText`, … et leurs négations) qui **lèvent** en cas d'échec et **retournent `void`** (no-leak ; contrat « vérifie ou lève », jamais de `boolean` — le besoin booléen est couvert par les prédicats `is…`/`contains…`, BF-SYNC-08). *(D22)* |
| **BF-SYNC-10** | Le socle **doit** offrir **géométrie/capture** (`getLocation`, `getSize`, `getRect`, `getScreenshotAs`), **collections sans handle** (`count`, `getTexts`) et **attentes explicites** (`waitUntilVisible/Present/NotVisible/Clickable/Enabled/Disabled`, `waitForElement`, `waitForElementToDisappear`). |
| **BF-SYNC-11** | `WebSync` **doit** ajouter le **spécifique web** : `submit`, `doubleClick`, `contextClick`, `typeAndTab`, `setWindowFocus`, listes `<select>` (`selectByVisibleText`/`selectByValue`/`selectByIndex` et déselections, `getSelectOptions`/`getSelectOptionValues`, `getFirstSelectedOptionVisibleText`/`getSelectedVisibleTexts`/`getFirstSelectedOptionValue`/`getSelectedValues`, `containsSelectOption`), DOM/CSS (`getTextContent`, `getAriaLabel`, `getCssValue`, `hasClass`, `containsElements`). *(noms alignés Serenity, D3 maj)* |
| **BF-SYNC-12** | `MobileSync` **doit** ajouter les **gestes mobiles** : tap/doubleTap/longPress, swipe (coordonnées et par `By`+`SwipeDirection`), scroll/scrollTo, pinch/zoom, dragAndDrop ; clavier (`hideKeyboard`, `isKeyboardShown`, `pressKey`) ; orientation (`rotatePortrait/Landscape`, `getOrientation`) ; contexte natif/webview (`switchToNativeContext`, `switchToWebViewContext`, `getCurrentContext`) ; cycle de vie app (`launchApp`, `runAppInBackground`, `resetApp`) ; fichiers (`pushFile`, `pullFile`). |
| **BF-SYNC-13** | Le driver mobile **doit** être obtenu depuis le `WebDriver` Serenity du thread courant et casté **en interne** en `AppiumDriver` : **aucun type Appium** ne **doit** apparaître dans l'API publique. |
| **BF-SYNC-14** | La saisie d'une **valeur sensible** **doit** se faire via `type(By, Secret)` : le clair (`secret.value()`) est saisi dans le DOM, mais seul le rendu **masqué** apparaît dans le log d'action. C'est le **seul** point de déballage d'un `Secret` pour la saisie. |
| **BF-SYNC-15** | Au timeout, l'échec **doit** être traduit en `SyncException` porteuse d'un **message différencié** : « mauvaise page / page non chargée » si l'élément est absent ; « application instable » s'il est présent mais jamais interactable. Ces messages alimentent `TestFailureManager` et l'agent de maintenance (D9). |
| **BF-SYNC-16** | Le socle **doit** offrir un mode **soft assert** piloté par config (`qa.assertions.soft`, défaut `false`) **sans changer les signatures** (`should…` reste `void`) : en mode soft, les assertions **n'lèvent pas** mais sont **collectées** (par test, `ThreadLocal`) ; en **fin de test**, une **extension Jupiter** (`AfterTestExecutionCallback`, D22-bis) agrège et **fait échouer** le test avec le récapitulatif de **toutes** les assertions KO (style `assertAll`). Pas de mode « warning + vert ». Bascule par la **seule clé**, zéro ligne côté test. *(D22, impl étape 8)* |
| **BF-SYNC-17** | `WebSync` **doit** offrir deux actions exécutées par **JavaScript dans la page**, désignées par `By`, pour les composants pilotés par JavaScript dont l'action native Selenium reste sans effet : `clickViaJS(By)` (clic) et `typeViaJS(By, String)` (saisie qui **remplace** la valeur d'un `input` ou d'un `textarea` et déclenche les événements `input` et `change` ; tout autre élément est refusé par une erreur franche). Elles passent par le point de passage des actions mutantes (`actRaw` : attente selon le profil, garde d'activation, diagnostic `[ABSENT]` / `[DISABLED]`, reporting) et fonctionnent dans `within`. **Web uniquement.** Le recours au JavaScript **doit** rester explicite au point d'appel (ni mode global, ni repli automatique). Pas de variante `Secret` (BF-SYNC-14 reste le seul point de déballage). *(D3 maj 2026-10-17)* |

**Règles de gestion** : `fluentWait` est écrit **une seule fois** dans l'abstract, package-private, jamais
réimplémenté par les sous-classes (D3 maj). À l'intérieur, l'action délègue à l'API publique Serenity
`WebElementFacade` (résolue par `By`) pour réutiliser retry intégré, `waitUntil*` et reporting.

**Critères d'acceptation** (étape 8) : un test contre un site bidon valide (a) la réévaluation du
locator après mutation DOM sans changement d'URL, (b) les deux messages différenciés, (c) l'absence de
tout `WebElement` exposé dans l'API.

**État (impl 2026-07-13)** : **domaine SYNC web implémenté** (gestes mobiles qualifiés sur pilote simulé). Réalisé : moteur `fluentWait(By, Function)` + `poll` (testé), **profils `SyncTimeout`**
(`SHORT/MEDIUM/LONG/EXTRA_LONG`, clés `qa.sync.timeout.*`, cf. `serenity.conf.example`), **diagnostic
actif** (`SyncCondition` : `ABSENT/STALE/HIDDEN/DISABLED/OUT_OF_BOUNDS/INTERCEPTED`, message multi-codes),
toute la surface + `within` (deux-temps, no-leak), `type(By, Secret)`, les `should…` branchés sur le
soft-assert via `tryAssert` (testé). **Noms alignés strictement sur Serenity** (6 renommages, cf. D3 maj).
**Lot 2c (2026-08-02, validé au navigateur par `qa-test`)** : « une seule horloge » (C8) réellement
atteinte — les 8 actions mutantes agissent sur `WebElement` brut via `actRaw`, l'implicit wait est neutralisé
via `ConfigurableTimeouts`, `pageLoadTimeout` est appliqué (détail : D3 et `plan-remediation.md`).
**BF-SYNC-03 reste à implémenter**. Les deux emplacements de la sonde sont réservés dans `act()`.
BF-SYNC-15 (messages différenciés) : les libellés sont désormais portés
par `SyncCondition` (message multi-codes), le principe « absent vs instable » reste.

**Frontière API (tranchée, D15 — option A)** : `AbstractSyncManager` reste un moteur caché (package-private), mais ses méthodes
publiques (héritées par `WebSync`/`MobileSync`) sont **gelées** → garde-fou japicmp **élargi** (étape 10).
Les façades `WebSync` / `MobileSync` sont **`final`** : pas de surcharge côté projet, un défaut se corrige
dans le socle (D15).

---

### 3.2 Domaine DATA — Gestion des fichiers de données

**Objectif** : lire/écrire des jeux de données de test (Excel, CSV) derrière un contrat neutre,
permettant la bascule Excel↔CSV sans toucher au code de test.
**Composants** (package `data`) : `DataFileManager`, `DataFiles`, `DataFileException` (publics) ;
`AbstractDataFileManager` (`sealed`), `ExcelFileReaderWriter`, `CsvFileReaderWriter` (package-private).
**Réf.** : D5, D15, D18.

| ID | Besoin fonctionnel |
|---|---|
| **BF-DATA-01** | Le consommateur **doit** dépendre uniquement de l'interface `DataFileManager` ; les implémentations concrètes sont package-private (inaccessibles). |
| **BF-DATA-02** | Le socle **doit** modéliser une ligne en `Map<String,String>` (clés = en-têtes de colonnes) et un jeu en `List<Map<String,String>>` **en préservant l'ordre des lignes**. |
| **BF-DATA-03** | Le socle **doit** offrir : `readRows()` (source par défaut), `readRows(String source)` (feuille nommée), `getValue(int rowIndex, String column)` (accès ciblé), `writeRows(List…)` et `writeRows(String source, List…)`. |
| **BF-DATA-04** | `getValue` **doit** être 0-based (hors ligne d'en-têtes) et **ne jamais** renvoyer `null` (cellule vide → chaîne vide). |
| **BF-DATA-05** | L'instanciation **doit** passer exclusivement par la factory `DataFiles` : `excel(Path)`, `excel(Path, String password)`, `csv(Path)`, `csv(Path, char delimiter)`. Aucun `new` direct sur une impl. |
| **BF-DATA-06** | Le format **Excel** (Apache POI) **doit** gérer les classeurs `.xlsx`, y compris **chiffrés** (ouverts par mot de passe), et la notion de **feuille** comme « source nommée ». |
| **BF-DATA-07** | Le format **CSV** **doit** gérer le texte délimité (séparateur par défaut ou explicite) ; le paramètre `source` (feuille) **doit** être ignoré sans erreur. |
| **BF-DATA-08** | Toute défaillance (fichier introuvable, colonne absente, format invalide, classeur chiffré illisible, index hors bornes) **doit** être levée en `DataFileException` **unchecked**, l'exception bas-niveau (POI/IO) conservée en `cause`. |
| **BF-DATA-09** | Le modèle **doit** être directement consommable par `@ParameterizedTest`/`@MethodSource` (JUnit 5). |

**Règles de gestion** : code commun (mapping, en-têtes, validation, accès ciblé) dans
`AbstractDataFileManager` ; chaque format ne fournit que la lecture/écriture **brute**
(`readRawRows`/`writeRawRows`). Les tests dépendent de l'interface, jamais de l'impl (D5).

**Critères d'acceptation** (étape 8) : fixtures de fichiers (dont un `.xlsx` chiffré) ; un même test
passe en basculant `DataFiles.excel(...)` ↔ `DataFiles.csv(...)` sans autre modification.

---

### 3.3 Domaine SECRET — Récupération des secrets

**Objectif** : récupérer des credentials (mots de passe, tokens) via un contrat neutre, pour absorber
un changement d'outil de gestion des secrets sans impacter les projets appelants.
**Composants** (package `secret`) : `SecretManager`, `SecretManagers`, `Secret`, `SecretException`
(publics) ; `CyberArkApiClient` (package-private). **Réf.** :
D12, D15, D18, D19.

| ID | Besoin fonctionnel |
|---|---|
| **BF-SEC-01** | Le socle **doit** exposer une interface neutre `SecretManager` (sans type fournisseur) **et** une factory publique **`SecretManagers`** (package `secret`) seule porte d'accès : `SecretManagers.get()` (méthode **neutre**, tenue une fois) renvoie le `SecretManager`, cachant `CyberArkApiClient` (package-private). |
| **BF-SEC-02** | `SecretManager` **doit** offrir `Secret getSecret(String name)` (nom logique, cas courant) et `Secret getSecret(String safe, String object)` (cas multi-coffre piloté depuis le code). |
| **BF-SEC-03** | Toute récupération **doit** retourner un `Secret` (jamais un `String` nu), afin que la valeur soit **masquée par défaut** partout (cf. domaine MASK). |
| **BF-SEC-04** | Les **coordonnées d'infrastructure** du fournisseur (CyberArk AppID/Safe/Folder) **doivent** provenir de la **configuration** (`serenity.conf`, D19), résolues par l'implémentation ; le code de test ne fournit que ce qui **identifie** le secret. |
| **BF-SEC-05** | L'implémentation `CyberArkApiClient` **doit** reconstruire l'URL de l'API REST CyberArk depuis les paramètres, appeler l'API HTTP, et extraire le mot de passe de la charge JSON retournée. |
| **BF-SEC-06** | Changer de fournisseur de secrets **doit** se limiter à une nouvelle implémentation + une ligne d'injection, **zéro changement** chez les appelants. |

**Règles de gestion** : composant **singleton, stateless par requête**, thread-safe (D19). L'objet
requête (`SecretRequest`) a été abandonné (D12 maj) : l'identification par `name` ou `(safe, object)`
suffit. Erreurs traduites en `SecretException` **sans jamais exposer le secret** dans le message (D18).

**✅ Clos** : la factory publique **`SecretManagers`** (package `secret`, `get()` neutre) est le point d'accès
retenu (D15) ; elle cache l'impl `CyberArkApiClient` (package-private). Reste à brancher le corps à l'étape 8.

---

### 3.4 Domaine MASK — Masquage des valeurs sensibles

**Objectif** : garantir qu'**aucun secret n'apparaît en clair** dans les logs, les `TestStep` Serenity,
les dumps d'échec ou par concaténation accidentelle. **Risque OWASP** isolé (roadmap étape 7).
**Composants** : `Secret` (package `secret`) ; application par `TestFailureManager` et `WebSync`/`MobileSync`.
**Réf.** : D12, D14, D16-bis.

| ID | Besoin fonctionnel |
|---|---|
| **BF-MASK-01** | `Secret` **doit** être un type **immuable** encapsulant une valeur sensible, créé via `Secret.of(String)`. |
| **BF-MASK-02** | La valeur en clair **doit** n'être accessible que par `value()`, appelé **explicitement** (typiquement la saisie d'un champ). Tout appel à `value()` est un point sensible identifié. |
| **BF-MASK-03** | `toString()` **doit** renvoyer **toujours** le rendu masqué : un `Secret` loggué/concaténé par erreur ne **doit** jamais fuiter le clair. |
| **BF-MASK-04** | Le rendu masqué (`masked()`) **doit** permettre de **diagnostiquer/comparer** deux secrets **sans** reconstituer la valeur, via un préfixe visible + un hash court. `sha256Prefix()` expose le préfixe de hash seul. |
| **BF-MASK-05** | Le masquage **doit** être appliqué **en amont de toute écriture**. `TestFailureManager` **doit** appliquer le masquage **à la sérialisation** des `TestStep` (jamais depuis une sortie SLF4J brute). |
| **BF-MASK-06** | **Aucun secret en clair** ne **doit** apparaître dans les 3 artefacts `KO__…` ni dans le log live. |

**Format de masquage (acté, D12 ; amendé 2026-06-25)** : « **2 premiers caractères en clair + une étoile
par caractère masqué (longueur révélée) + 16 hexa de SHA-256** » (ex. secret de 8 car. :
`Bo****** (sha256:0a1b2c3d4e5f6a7b)`). C'est un **contrat de sortie versionné** (D16).
**Exception du 2026-12-14.** Pour un secret de deux points de code Unicode ou moins, le préfixe visible est supprimé. La longueur et le condensat tronqué restent visibles. Éviter les secrets courts, faciles à deviner.

Révéler 2 caractères **et la longueur** est un **compromis assumé** (périmètre de test, secrets CyberArk
en rotation → fuite de longueur sans impact ; la comparaison stricte passe par le préfixe SHA-256).

**État** : `Secret` est **implémenté et testé** (`SecretMaskingTest`, format D12). `TestFailureManager`
écrit le contenu en s'appuyant sur le masquage **à la source** (`toString()`, descriptions de steps déjà
masquées) et **masque la `value` des champs `<input type="password">`** du DOM capté avant écriture du
dump (2026-07-12, `maskPasswordInputs` + `PasswordMaskingTest` — cf. D16 amendé ; le registre
`ThreadLocal` envisagé a été écarté). **Risque résiduel** (secret reflété hors champ password) tracé
dans `points-attention.md`. **Reste** : la validation « zéro clair » **bout-en-bout** (BF-MASK-06) sur
vrai navigateur — projet consommateur dédié (D20), au pilote.

**Critères d'acceptation** (étape 7/8) : test prouvant l'absence de toute occurrence en clair du secret
dans `ERROR.log`, `FAIL.log`, le dump HTML et la sortie console, y compris en cas de log accidentel.

---

### 3.5 Domaine REPORTING — Remontée des résultats dans ALM

**Objectif** : publier l'avancement et le résultat des cas de test dans l'outil de gestion de tests
(ALM OpenText/HP), **automatiquement** (reporting AUTO). **Composants** (package `reporting`, tous package-private sauf `ReportingException`) :
`ReportingManager`, `TestExecutionReport`, `ExecutionStatus`, `AlmApiClient`. **Réf.** : D13, D15, D19.

| ID | Besoin fonctionnel |
|---|---|
| **BF-REP-01** | Le reporting **doit** être **AUTO** : un **listener interne** du socle (comme la capture d'échec) publie pour **chaque** test. Le consommateur **ne référence aucun type reporting** (tous package-private) — il pose `@WithTag("alm.testId:…")` + configure `qa.alm.*`. `ReportingManager` (interne) reste le **seam de swap** (ALM → autre = nouvelle impl). |
| **BF-REP-02** | Le cycle **doit** comporter **deux appels par test, émis par le listener** : `publishStart(String almTestId)` en début (« In Progress ») et `publishEnd(TestExecutionReport)` en fin (statut final). Résolution `@WithTag` : **aucun** tag `alm.testId` → **non remonté** (opt-out silencieux) ; **plusieurs** → le **premier**. |
| **BF-REP-03** | `TestExecutionReport` **doit** être un objet valeur neutre immuable (`almTestId` + `status`), **extensible** (durée, message d'erreur…) sans rompre la signature de `publishEnd`. |
| **BF-REP-04** | `ExecutionStatus` **doit** énumérer `IN_PROGRESS`, `PASSED`, `FAILED`. |
| **BF-REP-05** | La résolution de l'identifiant ALM **doit** être **interne** à `AlmApiClient` : le code de test ne manipule **jamais** de coordonnées ALM brutes. |
| **BF-REP-06** | Le mapping test↔ALM **doit** offrir **deux modes alternatifs** (pilotés par config, jamais cumulés) : **mode annotation** (`@WithTag("alm.testId:1042")` lu par réflexion via `TestAnnotations`) et **mode fichier** (mapping externe **à deux colonnes** : adresse complète du test côté Serenity ↔ adresse complète de l'instance de test côté ALM ; une ligne = une correspondance, sans recompilation). |
| **BF-REP-07** | Les **coordonnées ALM** **doivent** suivre deux profils config : **défaut** (domain/project/test plan/test set dans `serenity.conf`, test instance ID par test) et **tout fichier** (toutes coordonnées dans le fichier ; clés `qa.alm.*` ignorées). |
| **BF-REP-08** | L'**authentification** **doit** lire le login via `qa.alm.login` (`serenity.conf`) et récupérer le **mot de passe via `SecretManager`** (CyberArk) — **jamais** en clair dans la config. |
| **BF-REP-09** | La remontée **doit** être désactivable par `qa.reporting.enabled` (défaut `true`) sans toucher au code. |
| **BF-REP-10** | Chaque appel **doit** être **stateless** : ouverture/fermeture de sa propre session ALM, aucune session partagée entre threads (sûreté en parallèle Serenity). |

**Tranché** : reporting **AUTO** → **pas de factory**, types d'usage package-private (D13/D15) ; version ALM
cible **24** (impl sur doc technique v24 — assez récente pour rester compatible v25/26) ; mode fichier =
mapping à **2 colonnes** (adresse test Serenity ↔ adresse instance de test ALM).
**⚠️ Reste à figer (étape 8, non bloquant)** : le **nom des colonnes** du fichier de mapping.

---

### 3.6 Domaine FAIL — Capture d'échec et artefacts

**Objectif** : produire automatiquement, pour **chaque test KO**, un jeu d'artefacts de diagnostic
**uniforme sur les 17 projets**, consommé par l'agent `qa-maintenance` et la récupération CI.
**Composants** (package `failure`, `public final` car chargés par ServiceLoader) : `TestFailureManager`, `RawDomCaptureListener`. **Réf.** : D8, D16, D16-bis, D9.

| ID | Besoin fonctionnel |
|---|---|
| **BF-FAIL-01** | Pour un test **KO uniquement**, le socle **doit** créer un dossier `KO__{ENV}__{NomDuTest}__{ts}/` (délimiteur `__`) contenant **toujours** `ERROR.log` (synthétique) et `FAIL.log` (trace complète), et **un dump HTML par step en erreur** (cf. BF-FAIL-08). **Aucun artefact** pour un test OK. |
| **BF-FAIL-02** | Le mécanisme **doit** s'activer **nativement** par la seule présence du jar, via le **ServiceLoader de JUnit Platform** : `TestFailureManager` (package `failure`) implémente lui-même `TestExecutionListener`, déclaré dans `META-INF/services/org.junit.platform.launcher.TestExecutionListener`, auto-enregistré par le `Launcher` que Surefire lance. **Aucun type public, aucune annotation, aucun import** côté consommateur. *(Confirmé via `qa-test` : Serenity découvre **aussi** un `StepListener` déclaré en services, utilisé pour la capture du DOM brut — BF-FAIL-08 ; cf. D16.)* |
| **BF-FAIL-03** | L'option « annotation » (ex. `@ExtendWith(...)`) est **explicitement rejetée** : une annotation oubliée produirait une absence silencieuse d'artefacts. L'opt-out **doit** se faire par configuration, pas par omission de code. |
| **BF-FAIL-04** | Les contenus **doivent** être bâtis **en Java** à partir du `TestOutcome` Serenity (`getTestSteps()` + `TestStep.getException()`/`getErrorMessage()`), **sans buffer maison**, en appliquant le **masquage** (BF-MASK-05). |
| **BF-FAIL-05** | Le mécanisme **doit** être paramétrable par clés de config **toutes dotées d'une valeur par défaut** (figées en constantes `TestFailureManager`), unifiées sous `qa.failure.artefacts.*` : `.enabled` (`true`, opt-out), `.outputDir` (`target/qa-results`), `.dumpHtml` (`true`). Le `{ENV}` du nommage `KO__` **n'est pas une clé du socle** : il est lu de l'**environnement Serenity actif** (propriété `environment`, D19) — source unique. |
| **BF-FAIL-06** | Le **format de sortie** (emplacement, nommage `KO__…` à délimiteur `__`, `ERROR.log`/`FAIL.log`/un dump HTML par step en erreur) est un **contrat versionné gravé** (D8) : l'implémentation interne peut changer librement, mais **changer le format est un breaking change** (SemVer). |
| **BF-FAIL-07** | La répartition des responsabilités **doit** être respectée : **Surefire** = exécution/répertoire/parallélisme ; **Serenity** = historique des steps ; **Logback** = log live ; **`TestFailureManager`** = détection KO + collecte + dumps HTML + nommage + écriture des fichiers + masquage. |
| **BF-FAIL-08** | Le **dump HTML doit être un DOM rendable**, pas la vue « rapport » de Serenity (markup échappé pour Prism). Le DOM brut **doit** être capté **au moment de l'échec de chaque step** (`StepListener#stepFailed`, driver vivant) par `RawDomCaptureListener`, mémorisé en `ThreadLocal` (sûr en parallèle), puis **consommé** par `TestFailureManager` dans `executionFinished`. **Repli** : si aucun DOM brut n'est disponible, retomber sur la source HTML stockée par Serenity pour la feuille KO. Chaque fichier **doit** porter le nom de la step où l'échec s'est produit (en mode soft, la sous-étape de vérification), pas de la step parente ; même nom → suffixes `-2`, `-3`. *(Option A, D16.)* |

**Critères d'acceptation** (étape 8) : un test KO produit `ERROR.log`, `FAIL.log` et un dump HTML par step en erreur au bon emplacement,
nommés selon D8, masqués, indépendamment de tout `logback.xml` local ; un test OK ne produit rien ;
deux échecs simultanés (parallèle) n'entrent pas en collision (chemins uniques).

**État** : composant **implémenté et testé** (`TestFailureArtefactsTest` : nommage, `sanitize`,
`failingLeaf`, écriture des fichiers dont un dump par step en échec ; capture du DOM brut via `RawDomCaptureListener` ; masquage des
champs password du dump via `maskPasswordInputs` + `PasswordMaskingTest`).
**✅ Point ouvert clos** : noms de clés + défauts figés (constantes `TestFailureManager`) et contrat de
sortie gravé (D8). **Reste** : validation « zéro clair » bout-en-bout au pilote (BF-MASK-06, D20).

---

### 3.7 Domaine LOG — Journalisation (log live)

**Objectif** : fournir un **log live uniforme par défaut** (console/fichier pendant le run), activé sans
configuration, surchargeable par projet. **Composant** : `LogbackConfigurator` (package `log`).
**Réf.** : D14, D16-bis, D17, D19.

| ID | Besoin fonctionnel |
|---|---|
| **BF-LOG-01** | Le socle **doit** fournir une configuration Logback par défaut, **activée par la seule présence du jar** (`Configurator` via ServiceLoader, chargeant `logback-socle.xml`). |
| **BF-LOG-02** | La config par défaut **doit** cibler le **namespace de log stable `"qa"`**, **indépendant du base package** (D17), avec un niveau réglable par la clé `qa.logger.level` (défaut **`WARN`**, discret). |
| **BF-LOG-03** | L'ordre de résolution **doit** être : `logback-test.xml` → `logback.xml` → **Configurator du socle** → défaut nu. Un `logback.xml` local **gagne** (opt-out explicite) ; le supprimer fait **retomber sur le default du socle**, jamais sur rien. |
| **BF-LOG-04** | Il **ne doit pas** exister de façade de log publique maison (`QaLogger` supprimée). `WebSync`/`MobileSync` **doivent** logguer leurs actions via un `org.slf4j.Logger` natif sous le namespace `"qa"`. |
| **BF-LOG-05** | Le log live **doit** être strictement distinct des artefacts `KO__` (écrits en Java, BF-FAIL-04) : la config Logback n'influence **pas** ces artefacts. |

**Règles de gestion** : initialisation **one-time** au démarrage JVM (D19). Le binding Logback est
aujourd'hui fourni en scope `runtime` (transmis à l'exécution sans polluer la compilation des
consommateurs).

**✅ Tranché (étape 6, D16-bis)** : `LogbackConfigurator` doit implémenter
`ch.qos.logback.classic.spi.Configurator`, ce qui exige Logback en **compile**. Le scope passe donc à
`compile` et le couplage au binding est interdit côté consommateur par une **règle ArchUnit** (ENF-02),
non plus par l'isolation de scope. **Application à l'étape 8** : scope, `Configurator`, resources
`logback-socle.xml` + `META-INF/services/...`, règle ArchUnit — en un seul lot (duo indissociable).

---

### 3.8 Domaine ERR — Gestion transverse des erreurs

**Objectif** : une hiérarchie d'exceptions maison **unchecked**, support des signatures publiques et de
l'outillage de maintenance. **Composants** : `QaToolkitException` + `SyncException`, `DataFileException`,
`SecretException`, `ReportingException` (racine `com.example.qa` pour la racine ; chaque sous-type dans
sa fonctionnalité). **Réf.** : D18, D9, D15.

| ID | Besoin fonctionnel |
|---|---|
| **BF-ERR-01** | Toutes les exceptions du socle **doivent** être **unchecked** (étendre `RuntimeException` via la racine), pour ne pas polluer le code de test de `throws`/`try-catch`. |
| **BF-ERR-02** | La racine **doit** être `QaToolkitException`, **abstraite** : un seul `catch (QaToolkitException)` attrape **toute** erreur d'origine socle (clé pour l'outillage de maintenance D9) ; le consommateur ne l'instancie ni ne la lève. |
| **BF-ERR-03** | Le socle **doit** offrir **4 sous-types par domaine** (`SyncException`, `DataFileException`, `SecretException`, `ReportingException`) et **aucun** sous-type par *nature* d'erreur (la nature voyage dans le **message + la `cause`**). Chaque sous-type est `final`, rangé dans sa fonctionnalité, ses constructeurs sont package-private : le consommateur l'**attrape**, seul le socle la **lève**. |
| **BF-ERR-04** | Les exceptions tierces ***checked*** (I/O fichier, HTTP) **doivent** être **converties en unchecked à la frontière** (exception translation), l'originale conservée en **`cause`** (stacktrace complète dans `FAIL_*.log`). |
| **BF-ERR-05** | Chaque exception **doit** offrir les constructeurs `(String message)` et `(String message, Throwable cause)` (package-private pour les sous-types, `protected` pour la racine). |
| **BF-ERR-06** | `SyncException` **doit** déduire son message différencié de la `cause` du `TimeoutException` Selenium (dernière exception ignorée) — cf. BF-SYNC-15. |
| **BF-ERR-07** | Le message d'une `SecretException` **ne doit jamais** contenir de secret en clair. |

**Politique des clauses `throws` (tranchée, D18)** : les exceptions étant unchecked, **aucune signature
ne déclare `throws`** ; les exceptions sont documentées en `@throws` Javadoc uniquement. Les
`throws SyncException`/`DataFileException` qui subsistaient sur `sync`/`data` ont été retirés (idiome
standard Selenium/Serenity/JUnit).

---

### 3.9 Domaine CONF — Configuration

**Objectif** : un socle **agnostique du fichier de config**, lisant 100 % via Serenity, toutes les clés
ayant un défaut. **Réf.** : D19, D16, D13.

| ID | Besoin fonctionnel |
|---|---|
| **BF-CONF-01** | Le socle **ne doit créer aucune couche de config maison** : il lit ses clés via l'API de config Serenity (`EnvironmentSpecificConfiguration` / system properties), qui fusionne `serenity.conf` + `serenity.properties` + system props. |
| **BF-CONF-02** | Toute clé propre au socle **doit** avoir une **valeur par défaut** : si le consommateur ne configure rien, le socle fonctionne. |
| **BF-CONF-03** | Les clés **doivent** fonctionner indifféremment depuis `serenity.conf` **ou** `serenity.properties`, selon la précédence Serenity **vérifiée (4.2.22)** : **propriétés système `-D…` / env > `serenity.conf` > `serenity.properties`** (blocs `environments { <name> }` sélectionnés par la propriété `environment`). |
| **BF-CONF-04** | Le registre des clés du socle comprend au moins : `qa.failure.artefacts.{enabled,outputDir,dumpHtml}`, `qa.reporting.enabled`, `qa.alm.*` + `qa.alm.login`, `qa.logger.level`, `qa.archunit.basePackage`, `qa.assertions.soft` (défaut `false`, D22). Le `{ENV}` du nommage `KO__` n'est pas une clé socle (lu de l'`environment` Serenity, D19). |

---

### 3.10 Domaine VER — Versioning & gouvernance des dépendances

**Objectif** : un versioning **imposé par le socle, centralisé, reproductible et compatible Maven 4**.
**Composants** : `qa-parent` (Parent POM), Maven Wrapper, `maven-enforcer-plugin`. **Réf.** : D6, D6-bis,
D21, D7, roadmap étapes 2 et 10.

| ID | Besoin fonctionnel |
|---|---|
| **BF-VER-01** | Les projets consommateurs **doivent** hériter du **Parent POM `qa-parent`** avec une **version épinglée explicite** ; ils ne gèrent **aucune** version (dépendance ou plugin) eux-mêmes. |
| **BF-VER-02** | Les métaversions `RELEASE`/`LATEST` **doivent** être **interdites** (supprimées en Maven 4) ; une montée de version = **une ligne** à changer par projet, idéalement par outil (`versions:update-parent` / Renovate / Dependabot). |
| **BF-VER-03** | Tous les builds **doivent** utiliser **exactement Maven 3.9.9** via le **Wrapper** (`./mvnw`), indépendamment du Maven global. |
| **BF-VER-04** | L'**enforcer** **doit** imposer : `requireMavenVersion [3.9.9,5.0.0)`, `requireJavaVersion [17,)`, `banDynamicVersions` (snapshots et ranges tolérés), `bannedDependencies` (un **seul** binding SLF4J : Logback). |
| **BF-VER-05** | Le socle **doit** imposer les versions de **Selenium et Serenity** (non négociables côté consommateur) et les transmettre en scope `compile` (réexport, y compris JUnit 5). |
| **BF-VER-06** | Le versioning **doit** être **SemVer strict** : jamais de breaking change en mineur/patch, ni sur l'API publique, ni sur le **contrat de sortie** (BF-FAIL-06). |
| **BF-VER-07** | À partir de la 1ʳᵉ release, un **garde-fou de compatibilité** (japicmp/revapi) **doit** faire échouer le build sur breaking change non intentionnel, baseline = dernière version publiée (périmètre = types publics du socle ; surface héritée d'`AbstractSyncManager` incluse, cf. D15/C7). |
| **BF-VER-08** | Un **mécanisme d'échappement** **doit** permettre de figer ponctuellement un projet (non-merge de la PR de bump / `git revert`). |
| **BF-VER-09** | Un élément d'API retiré **doit** d'abord être marqué `@Deprecated` (+ remplacement en Javadoc) en version **mineure**, et **ne peut être supprimé qu'après ≥ 3 versions mineures** de coexistence (déprécié en `x.y` → retirable au plus tôt en `x.(y+3)`). Unique entorse bornée au SemVer strict. *(D21)* |
| **BF-VER-10** | La publication d'une release **doit** être **déclenchée manuellement par le mainteneur**, **uniquement** sur **CI verte** (non-régression BF-VAL-05 passée). Pas de publication automatique sur tag/branche. *(D21)* |
| **BF-VER-11** | La non-régression **doit** bloquer la release via un **gate Maven** : `deploy` n'est atteignable que si `verify` (tests + japicmp + ArchUnit) passe — gate **dans le build**, indépendant de l'outil d'intégration (D7). *(D21)* |

---

## 4. Exigences non-fonctionnelles (rappel fonctionnellement structurant)

| ID | Exigence | Réf. |
|---|---|---|
| **ENF-01 — Thread-safety** | Aucun `static` mutable partagé (`static` ⇒ `final` + immuable/thread-safe/`ThreadLocal`) ; confinement du driver au thread courant ; chemins d'artefacts uniques. Portées par composant : `WebSync`/`MobileSync` par instance (driver du thread) ; `DataFileManager` par usage ; `SecretManager`/`ReportingManager` singleton stateless ; `TestFailureManager` sans état. | D19 |
| **ENF-02 — Garde-fous ArchUnit** | Règles **ArchUnit** embarquées dans le jar `qa-socle`, imposées aux 17 consommateurs via Surefire `dependenciesToScan` + `qa.archunit.basePackage` (Parent POM) : (1) « pas de champ `static` non-`final` » ; (2) **pas de dépendance à `ch.qos.logback..` hors `com.example.qa.log`** (le consommateur passe par SLF4J, pas par le binding). | D19 (option α), D16-bis |
| **ENF-03 — Neutralité de l'adoption** | Le base package `com.example.qa` et le `groupId` sont des **placeholders** personnalisés à l'adoption (1 refactor IDE + 2 `<groupId>`) ; les configs runtime (`"qa"`, `serenity.conf`) sont **package-agnostiques** et ne changent pas à l'adoption. | D17 |
| **ENF-04 — Compatibilité CI** | Le socle et ses conventions restent compatibles avec la config Jenkins (autre équipe) ; en cas de divergence, compromis. | D7 |
| **ENF-05 — Robustesse synchro** | Le polling `fluentWait` (~250 ms, timeout configurable) absorbe les exceptions transitoires sans faire échouer prématurément le test. | D3 |

---

## 5. Stratégie de validation (besoins de test du socle)

| ID | Besoin | Réf. |
|---|---|---|
| **BF-VAL-01** | Le test principal **doit** être un **projet consommateur dédié** exerçant le socle contre un **site web bidon** (vrai navigateur : absences d'éléments, locators changés, timeouts → valide messages différenciés, artefacts `KO__`, masquage). | D20 |
| **BF-VAL-02** | Les clients HTTP (`CyberArkApiClient`/`AlmApiClient`) **doivent** être testés via **WireMock** (pas de serveur réel). | D20 |
| **BF-VAL-03** | Les formats data (`Excel`/`CSV`) **doivent** être testés sur **fixtures** de fichiers (dont un `.xlsx` chiffré). | D20 |
| **BF-VAL-04** | `TestFailureManager` **doit** être validé sur la production des 3 artefacts + masquage depuis un `TestOutcome` Serenity. | D20 |
| **BF-VAL-05** | La **non-régression CI** = tests unitaires socle + projet consommateur dédié, exécutés contre **chaque version avant publication** (pas de dispositif isolé). | D20, D6 |

---

## 6. Matrice de traçabilité (synthèse)

| Domaine | Besoins | Composants | Décisions | Étape roadmap | État signatures |
|---|---|---|---|---|---|
| SYNC | BF-SYNC-01…17 | `WebSync`, `MobileSync`, `AbstractSyncManager`, `SwipeDirection`, **`SyncTimeout`**, `SyncException` (publics) ; `SyncCondition`, `SoftAssertions` (package-private) ; `SoftAssertionExtension` (`public final`, ServiceLoader) | D3, D4, D22, D22-bis | 6 → 8 | ✅ **web implémenté** (2026-07-13 : moteur, surface, `within`, `should…`/soft-assert, profils, diagnostic) et **validé au navigateur** (2026-08-02 : C8, `pageLoadTimeout`) ; noms alignés Serenity ; sonde JS en attente (BF-SYNC-03), mobile simulé |
| DATA | BF-DATA-01…09 | `DataFileManager`, `DataFiles`, `Abstract…`, `Excel`/`Csv…` | D5 | 6 → 8 | ✅ figées |
| SECRET | BF-SEC-01…06 | `SecretManager`, **`SecretManagers`** (factory), `CyberArkApiClient` | D12 | 6 → 8 | ✅ figées + factory |
| MASK | BF-MASK-01…06 | `Secret` (+ `TestFailureManager`) | D12, D14, D16, D16-bis | 6/7 → 8 | ✅ signatures + format D12 + **masquage `Secret` et DOM (password) implémentés & testés** ; T18 sur Chromium, pilote à confirmer |
| REPORTING | BF-REP-01…10 | `ReportingManager`, `TestExecutionReport`, `ExecutionStatus`, `AlmApiClient` (tous **package-private**) | D13 | 6 → 8 | ✅ figées + **AUTO** (types package-private, pas de factory) |
| FAIL | BF-FAIL-01…08 | `TestFailureManager`, `RawDomCaptureListener` | D8, D16, D16-bis | 6 → 8 | ✅ hook + clés + contrat gravé ; **impl + tests faits** (DOM brut option A) |
| LOG | BF-LOG-01…05 | `LogbackConfigurator` | D14, D16-bis, D17 | 6 → 8 | ✅ constantes + scope tranché (`compile` + ArchUnit) |
| ERR | BF-ERR-01…07 | `QaToolkitException` (abstraite, racine) + 4 sous-types `final` (un par fonctionnalité) | D18 | 3 (✅) | ✅ figées (sans `throws`) ; reparties par fonctionnalité le 2026-10-17 |
| CONF | BF-CONF-01…04 | (transverse, Serenity) | D19 | 4 (✅) → 8 | n/a |
| VER | BF-VER-01…11 | `qa-parent`, Wrapper, Enforcer | D6, D6-bis, D21, D7 | 2 (✅) , 10 | 🟡 partiel |
| VAL | BF-VAL-01…05 | projet consommateur, WireMock, fixtures | D20 | 5 (✅) → 8/9 | n/a |

---

## 7. Points ouverts consolidés (à clore avant gel / implémentation)

1. ~~**Gouvernance versioning** (BF-VER) — N de dépréciation, critère de publication, gate de release.~~
   **✅ Clos (D21)** : dépréciation **≥ 3 versions mineures** (BF-VER-09) ; publication **mainteneur
   manuel sur CI verte** (BF-VER-10) ; **gate Maven `deploy` après `verify`** (BF-VER-11).
2. ~~**Confirmations externes** — précédence config Serenity 4.2.22, version ALM (~18.4), format du
   fichier de mapping ALM.~~ **✅ Clos** : précédence **vérifiée** (`-D…`/env > `serenity.conf` >
   `serenity.properties`, BF-CONF-03) ; **ALM v24** ; mapping = **2 colonnes** Serenity↔ALM (D13).
   Seul reliquat **non bloquant** : nom des colonnes du fichier (étape 8).
