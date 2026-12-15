# Décisions d'architecture actées

> Registre des décisions prises lors de la conception des agents/skills QA.
> Sert de référence aux agents et de mémoire d'équipe.

## D1 — Tests sans Cucumber/Gherkin

Le socle et les tests sont écrits **en Java pur**, avec **JUnit 5** et **Serenity BDD**,
**sans** Cucumber ni fichiers `.feature`. Architecture **Page Object Model**.

## D2 — JUnit 5 directement (pas de migration)

Le socle part **directement sur JUnit 5**. La migration depuis JUnit 4 se fait à la transition
des projets et reste invisible. Aucune skill de migration n'est nécessaire.

## D3 — Synchronisation : `WebSync` + `fluentWait` + flag JS

- Hiérarchie : **`AbstractSyncManager`** (moteur commun `fluentWait` + flag JS) →
  **`WebSync`** (web, WebDriver) / **`MobileSync`** (mobile, Appium).
- **But produit** : exposer aux projets consommateurs une surface familière proche de `WebElement`
  / `WebElementFacade`, mais avec une **synchronisation intégrée à chaque méthode**. Un appel
  `webSync.click(by)`, `selectByLabel(by, label)` ou `getText(by)` ne doit jamais dépendre d'un
  `WebElement` capturé à l'instant T : le locator est réévalué dans une boucle de polling jusqu'à ce
  que l'élément soit réellement présent/interactable/lisible, puis l'opération native est déléguée à
  Selenium/Serenity.
- **`fluentWait` = le cœur de la synchro** (pièce maîtresse, pas une simple signature). C'est une
  **vraie méthode d'attente** dont le contrat d'implémentation (étape 8) est :
  - un **timeout** (délai maximal d'attente) ;
  - un **polling court** (~250 ms) ;
  - une **résolution dans le lambda** (la condition/action à satisfaire) ;
  - une **boucle qui ignore** les exceptions transitoires de re-render :
    `NoSuchElementException`, `StaleElementReferenceException`,
    `ElementNotInteractableException`, `ElementClickInterceptedException` *(liste à compléter si
    besoin à l'implémentation)*.
- **Règle absolue** : **toute** action/lecture/état rattaché à un élément (le périmètre `WebElement`)
  passe **systématiquement** par `fluentWait`. Aucune interaction directe hors de ce moteur, aucun
  `WebElement` vivant conservé entre deux steps.
- Méthode complémentaire : **flag JavaScript injecté** (un simple drapeau, pas du code applicatif).
  Sa disparition signale un chargement/re-render en cours ; on poll l'élément cible jusqu'au timeout.
- Justification : SPA Angular/React/Vue avec mutations du DOM **sans** changement d'URL ni de state.
  Attendre l'état stable de l'élément cible en absorbant les exceptions est plus robuste que de
  chasser un spinner/overlay.

### Mise à jour (étape 6) — composition sur Serenity `WebElementFacade`

Acté lors de l'écriture des signatures (étape 6), **sans renier le `fluentWait` maison** :

- **`fluentWait` reste le chef d'orchestre** de la synchro (moteur SPA « relou », testé/approuvé).
  Il vit dans `AbstractSyncManager`, est **package-private** (il était `protected` jusqu'à la
  réorganisation du 2026-10-17, cf. D15) et **n'est jamais réimplémenté** par les sous-classes — écrit
  **une seule fois**.
  *État actuel : coquille typée renvoyant `null` ; le corps réel (spec ci-dessus) est l'étape 8.*
- **À l'intérieur** du `fluentWait`, l'action ne manipule **pas** durablement un `WebElement` Selenium
  brut : elle ré-résout le `By`, puis
  **délègue à l'API publique Serenity `WebElementFacade`** (résolue par `By` via `$(By)` /
  `wrapWebElement`). On **réutilise** ainsi, sans réinventer ni forker : le retry intégré des éléments
  « pas prêts » (`NUMBER_OF_TRIES_FOR_UNREADY_ELEMENTS = 12`), l'absorption de
  `Stale/NoSuch/NotInteractable`, les `waitUntil*`, le chaînage imbriqué et le **reporting Serenity**.
  *Le fork de `WebElementFacadeImpl` a été écarté (dépend de types internes Serenity → couplage fragile).*
- **No-leak (D3)** : **aucune** méthode ne rend de `WebElement`/`WebElementFacade` vivant. Tout passe
  par `By` et renvoie des **valeurs**. La recherche imbriquée (ex-`findElement` contextuel) passe par
  **`within(By)`** (retour covariant `WebSync`/`MobileSync`), qui ré-résout des `By` relatifs (jamais
  stale) — remplace l'exposition d'un handle.
- **Couverture** : `AbstractSyncManager` porte **toute** la surface commune `WebElement` +
  `WebElementFacade`/`WebElementState` (actions, lectures, états, assertions `should*` → `void`,
  géométrie, collections `count`/`getTexts`, attentes). `WebSync` n'ajoute que le **spécifique web**
  (`submit`, double/contextClick, `<select>` HTML, CSS, focus fenêtre…). Les `WebElement`/`Select`
  natifs restent **encapsulés** (pas de `WebElementManager`).
- **Non-objectif** : réimplémenter Selenium/Serenity. Le socle les **compose** pour fournir une API
  de test plus stable : mêmes opérations attendues par les PageObjects, mais synchronisées,
  masquées et diagnostiquées de façon uniforme.

### Messages d'erreur différenciés (alimentent `TestFailureManager` et l'auto-fix)

- Élément **absent** au timeout → « mauvaise page / page non chargée ».
- Élément **présent mais jamais interactable** → « application instable ».

### Mise à jour (revue externe 2026-07-07) — une seule horloge + dernière exception (C8)

Deux exigences d'implémentation ajoutées au contrat du `fluentWait` (cf. revue-socle §6-bis/C8) :

- **Une seule horloge** : la délégation à `WebElementFacade` empile ses propres retries
  (`NUMBER_OF_TRIES_FOR_UNREADY_ELEMENTS = 12`) et les waits implicites Serenity **sous** la boucle
  maison → timeout effectif multiplicatif (`timeout_socle × retries_facade × implicit_wait`). Les
  horloges de la couche déléguée doivent être **neutralisées** (timeout facade court, implicit wait à 0,
  défauts posés dans `serenity.conf.example`) : le `fluentWait` du socle est la **seule** horloge.
- **Tracking de la dernière exception ignorée** : les messages différenciés ci-dessus se déduisent de la
  **dernière exception absorbée** au moment du timeout. Selenium `FluentWait` la porte nativement (cause
  du `TimeoutException`) ; la signature maison (`Supplier<T>`) **non** → la boucle doit la mémoriser
  explicitement et la joindre en `cause` de la `SyncException` (cohérent avec D18).

### Mise à jour (implémentation étape 8, 2026-07-13) — modèle réalisé

Le domaine SYNC **web** est implémenté (78 méthodes ; gestes `MobileSync` différés). Choix actés à
l'implémentation, tous validés en séance :

- **Deux étages d'attente, jamais empilés** :
  - *chargement de page* : `document.readyState` via la stratégie native
    `serenity.driver.page.load.strategy=normal` + plafond `qa.sync.pageLoadTimeout` (défaut **2 min**) ;
  - *résolution/render d'un objet* : le `fluentWait` maison (polling + ré-résolution du `By`).
  - Le **DOM-stability** (attendre N ms de « silence » du DOM) est **écarté** (non fiable, ajoute des
    attentes mortes). Pour « attendre qu'une zone soit prête », on attend un **élément témoin** via
    `fluentWait`.
- **Profils de timeout `SyncTimeout`** (enum publique du package **`sync`**, choisi à la construction — `new WebSync()`
  = `MEDIUM`, `new WebSync(SyncTimeout.LONG)`) : `SHORT/MEDIUM/LONG/EXTRA_LONG` (défauts **5/15/60/120 s**),
  chacun adossé à une clé `qa.sync.timeout.<profil>` **pilotable** (jamais de durée en dur dans les
  PageObjects). Pas de catégories libres. Polling `qa.sync.pollingInterval` (250 ms).
- **Signature du moteur** : la coquille `fluentWait(Duration, Supplier<T>)` (alors `protected`, aujourd'hui package-private, D15) est
  remplacée par **`fluentWait(By, Function<WebElementFacade,T>)`** — le `By` est intrinsèque au moteur
  (résolution paresseuse + diagnostic). Cœur « pur » testable : `poll(...)` (boucle + absorption des
  transitoires + `buildSyncException`).
- **Diagnostic actif au timeout** (`SyncCondition`, enum package-private du package `sync`) : chaque condition ≡ une
  exception Selenium (1:1), classée par la **plus spécifique** (`classify`). Au timeout on **sonde
  l'état réel** dans l'**ordre du flux** `ABSENT → STALE → HIDDEN → DISABLED → OUT_OF_BOUNDS →
  INTERCEPTED` (interception en dernier, via hit-test JS) et on remonte **toutes** les conditions en
  défaut : `cause` = dernière exception réelle, message multi-codes `[…]` (contrat `qa-maintenance`),
  latentes en `suppressed`. Une seule horloge (C8) : facade délégué à timeout **0**.
- **`within(container)`** = vue bornée **immuable**, résolution **deux-temps** (`resolve(container)` puis
  `.find(child)`) → no-leak et **localisation du maillon fautif** (container vs child) au débogage.
- **Assertions `should…`** : branchées sur le **soft-assert** (D22-bis) via le helper `tryAssert`
  (poll d'un de nos prédicats immédiats → `AssertionError` dans `AtomicStep.check`). On **ne
  délègue pas** aux `should*` de Serenity (leurs exceptions sont hétérogènes et incompatibles avec le
  mode soft). Messages en constantes, lisibles, non verrouillés.
- **Nommage — alignement strict sur Serenity** : le socle reprend **exactement** le nom de la méthode
  Serenity/Selenium qu'il appelle (c'est un wrapper de synchro, pas un renommage). 6 divergences
  corrigées : `isDisplayed→isVisible`, `selectByLabel→selectByVisibleText`,
  `deselectByLabel→deselectByVisibleText`, `getSelectedLabel→getFirstSelectedOptionVisibleText`,
  `getSelectedLabels→getSelectedVisibleTexts`, `getSelectedValue→getFirstSelectedOptionValue`.
- **Prédicats** (`is…`/`contains…`) : **état courant, ne lèvent jamais** (élément absent → `false`).
- **Reste (lot 2c)** : injection du **flag JS** de re-render, neutralisation C8 dans
  `serenity.conf.example` (implicit wait 0…), application du `pageLoadTimeout`, validation bout-en-bout
  au projet `qa-test`.

### Mise à jour (campagne navigateur 2026-08-02) — C8 réellement atteint

La validation au navigateur (`qa-test`, 25 tests) a montré que la ligne ci-dessus — « *une seule horloge
(C8) : facade délégué à timeout 0* » — **n'était pas vérifiée en production**. Trois mécanismes Serenity,
invisibles à la lecture de l'API et **non couverts par les tests unitaires** (cf. PA-7), maintenaient une
seconde horloge sous le `poll` du socle. Corrigé ainsi :

- **Le timeout confié à la facade vaut `1L`, jamais `0`.** Vérifié au bytecode : le constructeur applique
  `waitForTimeout = (param > 0) ? param : defaultWaitForTimeout()` — un `0` était donc interprété comme
  « non défini » et **remplacé par le défaut de 5 s**. On croyait neutraliser l'horloge : on l'activait.
- **Les actions mutantes n'utilisent plus le `WebElementFacade`.** `click`, `type` (×2), `typeAndEnter`,
  `typeAndTab`, `clear`, `doubleClick`, `contextClick` passent par `WithRetries.perform(..., 12)` —
  **12 tentatives × 250 ms**, constante **compilée**, sans clé de configuration : une seconde horloge
  impossible à neutraliser autrement qu'en ne l'invoquant pas. Ces **8 méthodes** agissent donc sur un
  `WebElement` **brut**, via le point de passage unique **`actRaw`**. Les **52 autres** (lectures,
  prédicats, `select…`, géométrie, attentes) restent sur la facade : l'audit bytecode établit qu'elles ne
  portent **aucun** mécanisme d'attente propre — leur comportement temporel est déjà celui du seul `poll`.
- **L'implicit wait est neutralisé via `ConfigurableTimeouts`**, pas via
  `driver.manage().timeouts().implicitlyWait(...)` : `WebDriverFacade` maintient son **propre** implicit
  timeout au-dessus du driver natif, et c'est celui-là que consulte la résolution d'élément. Régler le
  driver natif laissait la couche Serenity attendre ses 3 s — un prédicat coûtait ~3 s (T14 mesuré à 12 s)
  et une action **absorbait** l'attente au point de faire réussir un cas qui devait expirer (L4, L5).

**Non-régression de la composition (D3)** : Serenity reste utilisé pour ce qu'il apporte — résolution du
driver, `@Step`, rapports, `waitUntil*`, toute la surface de confort. Il n'est simplement plus une
**seconde horloge** sous la boucle. Ses méthodes d'action n'offraient d'ailleurs aucune capacité propre :
ce sont des compositions de `clear`/`sendKeys`/`Keys`/`Actions` appliquées au `WebElement` obtenu par
`getElement()`, reproduites à l'identique, avec **réémission explicite** du signal de reporting
(`StepEventBus…notifyScreenChange()`) — les captures d'écran restent donc produites.

**Garde ajoutée** : le `WebElement` natif **accepte silencieusement** un clic sur un élément désactivé
(le navigateur n'exécute rien et ne lève rien), là où la facade appelait `waitUntilEnabled()`. Sans
contrôle, le socle rendrait un **faux succès** — plus nuisible qu'un échec franc. `requireEnabled` lève
donc une exception **classifiable** (`DISABLED`), absorbée par le polling, produisant `[DISABLED]` au
timeout. Appliquée **aux 8** actions mutantes (donc plus stricte que Serenity, qui ne vérifiait que
`click`) : uniformité voulue.

**Classification élargie** : `ElementShouldBePresentException` → `ABSENT`,
`ElementShouldBeEnabledException` → `DISABLED`. Ces types Serenity héritent de
`org.openqa.selenium.TimeoutException` et étaient donc jugés **non transitoires** : le moteur les
remontait brutes et **sortait de sa propre boucle dès le premier tour**, sans retry ni diagnostic.
`TimeoutException` **nu** n'est délibérément **pas** mappé (trop large : masquerait de vraies erreurs).

**Résultat mesuré** (Chrome, 2026-08-02) : profils respectés (`SHORT` 1069 ms, `MEDIUM` 2123 ms, `MEDIUM`
réel 14 144 ms), diagnostics `[ABSENT]`/`[DISABLED]` produits, prédicats instantanés (12 124 ms → 25 ms),
aucune régression sur les artefacts. Détail complet : `plan-remediation.md`.

> ⚠️ Ces quatre constats reposent sur des **comportements internes non contractuels** de Serenity 4.2.22 :
> à rejouer à chaque bump (cf. **PA-15**).

### Mise à jour (2026-10-17) — actions exécutées en JavaScript (clic, saisie)

**Besoin** : dans une page dont un composant est piloté par du JavaScript (sélecteur de date, saisie
masquée, champ d'un formulaire React ou Angular), l'action native Selenium — `click`, ou `type` =
`clear()` + `sendKeys` — peut rester **sans effet visible**. L'automaticien doit alors pouvoir exécuter
l'action **par JavaScript dans la page**, sur ce composant précis.

**Décision** : `WebSync` offre **deux** actions exécutées en JavaScript, désignées par `By` (web
uniquement, rien dans `MobileSync`) :

| Méthode | Comportement |
|---|---|
| `clickViaJS(By)` | `arguments[0].click()` sur l'élément résolu. Saute les contrôles de l'interaction native : pas de défilement, pas de vérification de visibilité ni de recouvrement. |
| `typeViaJS(By, String)` | **Remplace** la valeur d'un `input` ou d'un `textarea` : focus, affectation par le **setter natif du prototype** (et non par la propriété de l'instance, que certains frameworks surveillent pour détecter un changement), puis événements `input` et `change`. Tout autre élément est refusé par une erreur franche (sinon l'appel réussirait sans effet). |

- **Nommage** : suffixe `ViaJS`, `JS` en **majuscules** (abréviation, pas de camel case), même règle pour
  toute future méthode du même type. Ces méthodes n'ont pas d'équivalent Selenium / Serenity : la règle
  « noms alignés sur Serenity » ne s'applique pas.
- **Même cadre que les autres actions mutantes** : elles passent par `actRaw` (attente selon le profil de
  timeout, garde d'activation, diagnostic `[ABSENT]` / `[DISABLED]`, reporting Serenity) et fonctionnent
  donc aussi dans `within`, y compris imbriqué. Un élément désactivé ou absent lève les mêmes erreurs que
  les actions natives.
- **Le recours au JavaScript est explicite** au point d'appel : jamais un mode global, jamais un repli
  automatique.
- **Pas de variante `Secret`** : la saisie d'un secret ne concerne que la connexion, au début des tests, et
  se fait avec `type(By, Secret)`. Un second point de déballage d'un `Secret` n'est donc pas créé (cf.
  BF-SYNC-14).
- **Enchaînement de techniques** : l'ancien socle enchaînait plusieurs techniques de clic avec une
  vérification de l'effet. Le socle ne le fait pas — seule la page connaît l'effet attendu —, mais une page
  peut l'écrire explicitement : `click`, vérification, puis `clickViaJS` si l'effet est absent.

**Options écartées** : surcharger `click` / `type` par sous-classe (granularité trop grossière, ne suit pas
dans `within`) ; un mode global ou par instance « actions en JavaScript » (change le comportement de toutes
les actions) ; un repli automatique quand l'action native « n'a pas d'effet » (cet état n'est pas
détectable de façon fiable, risque de double action) ; une méthode générique « exécuter ce script sur
l'élément » (ouvre en grand le contournement du socle).

**Dernier recours hors socle** : `QaPageObject` hérite de `PageObject` (Serenity) et donne accès à
`evaluateJavascript(…)`, `getDriver()` et `withAction()`. Ce chemin ne bénéficie ni du moteur d'attente, ni
du diagnostic, ni de `within`, ni du masquage d'un `Secret`, et la règle ArchUnit de PA-17 le signalerait.

**Vérification (2026-10-17)** : sur une page jetable, hors dépôts, dans Chrome : remplacement de la valeur,
prise en compte par un champ dont la propriété `value` est surveillée à la manière de React (alors qu'une
affectation naïve est ignorée), événement `change`, `within`, clic sur un bouton recouvert (le clic natif
lève `[INTERCEPTED]`), `[DISABLED]` sur un bouton désactivé, `[ABSENT]` sur un élément introuvable, erreur
franche sur un élément qui n'est pas un champ. **Non validé** sur de vrais frameworks (React, Angular,
Vue) : à faire dans `qa-test`, qui n'est pas modifié pour l'instant.

## D4 — Abstraction de la synchronisation (web + mobile)

- `AbstractSyncManager` (moteur `fluentWait` + flag JS **et** tout le contrat commun par `By`) →
  `WebSync` (web) / `MobileSync` (mobile, Appium).
- L'abstraction est justifiée par **deux drivers** (Selenium ↔ Appium) partageant **un moteur et une
  surface d'interaction communs**, écrits **une seule fois** dans l'abstract. Sans le mobile, une
  classe unique aurait suffi (aucune duplication dans une même classe).
- **Mobile pleinement câblé (étape 6)** : c'est possible **sans dépendance POM supplémentaire** —
  `io.appium:java-client` est déjà **transitif `compile` de `serenity-core`** (vérifié via
  `dependency:tree`). Comme **`AppiumDriver implements WebDriver`** et **`AppiumBy extends By`**, toute
  la surface commune fonctionne à l'identique en mobile ; `MobileSync` n'ajoute que les **gestes**
  qu'aucune brique ne couvre (tap/doubleTap/longPress/swipe/scroll/pinch/zoom/dragAndDrop, clavier,
  orientation, contextes natif/webview, cycle de vie app, push/pull de fichiers) + le type neutre
  `SwipeDirection`.
- **Neutralité du contrat (D12/D15)** : le driver mobile est obtenu via le `WebDriver` Serenity du
  thread courant, **casté en interne** en `AppiumDriver` — **aucun type Appium n'apparaît dans l'API
  publique** `MobileSync`.

## D5 — Gestion des fichiers de données : interface + abstract

- `interface DataFileManager` (contrat : `readRows`, `writeRows`, `getValue`).
- `AbstractDataFileManager implements DataFileManager` (code commun : validation des colonnes,
  mapping en `List<Map<String, String>>`, gestion des en-têtes).
- `ExcelFileReaderWriter` (Apache POI) et `CsvFileReaderWriter` (texte) en héritent. Depuis la
  réorganisation du 2026-10-17 (D15), `AbstractDataFileManager` est `sealed` et package-private (`permits`
  les deux formats), les deux impls sont `final` et package-private : seule la factory `DataFiles` les
  instancie.
  Suffixe `ReaderWriter` : le contrat couvre lecture **et** écriture, le nom l'assume
  (un simple `Reader` qui écrit serait trompeur).
- Les tests dépendent de l'**interface**, pas de l'implémentation → bascule Excel↔CSV sans toucher au code.

### Règle de décision interface / abstract / classe

- Plusieurs implémentations interchangeables → **interface**.
- Code commun entre elles → **abstract** (qui implémente l'interface).
- Les deux → **interface + abstract** (cas Excel/CSV).
- Une seule implémentation, pas d'alternative prévue → **classe simple** (ex. `TestFailureManager`).
  Une classe simple ne porte PAS le suffixe de contrat de façon obligatoire : `TestFailureManager`
  garde `Manager` parce qu'il décrit bien son rôle (orchestrer la production des artefacts), pas par
  convention d'interface.

> NB : `WebSync` n'est PAS une classe simple — elle étend `AbstractSyncManager` (cas D3/D4 :
> abstract justifiée par l'arrivée du mobile, sans interface car les impls ne sont pas
> interchangeables entre elles).

## D6 — Dépendance & versioning : Parent POM + RELEASE (historique, remplacée par D6-bis)

> **Statut** : décision conservée pour mémoire. Elle est **remplacée par D6-bis**, qui abandonne le
> mot-clé Maven `RELEASE` au profit d'une version épinglée explicite et d'une montée par outil.

- Les projets consommateurs **héritent d'un Parent POM** (`qa-parent`).
- La version du socle était référencée en **`RELEASE`** (dernière version stable) avec l'objectif
  initial de ne modifier aucun projet lors d'une montée de version.
- Garde-fous qui étaient **obligatoires** dans ce scénario pour compenser la non-reproductibilité du `RELEASE` :
  - **SemVer strict** : jamais de breaking change en mineur/patch.
  - **CI de non-régression** du socle **avant** toute publication de release.
  - **Mécanisme d'échappement** : possibilité de figer ponctuellement un projet sur une version précise en cas d'incident.
- Alternative documentée (non retenue) : **BOM** (1 ligne à bumper par projet) — plus reproductible mais ne supprime pas totalement les modifications.

## D7 — CI Jenkins gérée par une autre équipe

Jenkins est la cible mais piloté par une autre équipe. Pas de skill de pipeline Jenkins dédiée.
Le socle et les conventions doivent rester **compatibles** avec leur configuration ; en cas de divergence, on cherche un compromis.

## D8 — Convention de nommage des résultats

Voir [README](../../README.md#convention-de-nommage-des-résultats-de-tests).
Rappel du contrat : dossier `KO__{ENV}__{NomDuTest}__{ts}/` créé **uniquement** pour un test KO,
contenant **toujours** `ERROR.log` (synthétique) + `FAIL.log` (trace complète), et **un dump HTML par
step en erreur**. Aucun artefact pour un test OK.

**Gravé comme contrat de sortie versionné (étape 6)** : modifier ce format (nom de dossier ou des
fichiers) est un **breaking change** SemVer, traité comme l'API publique vis-à-vis du garde-fou (D16,
étape 10) — `qa-maintenance` (D9) et la collecte CI en dépendent. Précisions actées :
- **Noms de fichiers simplifiés** : `ERROR.log` / `FAIL.log` (sans répéter `ENV`/timestamp, déjà portés
  par le dossier) ; chaque HTML porte le nom de sa step en erreur. Deux steps de même nom donnent
  `{step}.html`, `{step}-2.html`, `{step}-3.html`…
- **Un dump par step en erreur** (2026-10-18, au lieu d'un seul) : en mode soft, chaque vérification en
  échec est une step du rapport (D22-bis) et doit avoir son DOM. En mode dur, une seule step échoue : un
  seul fichier, nommé comme avant. Avant la 1.0.0, sans coût SemVer ; `qa-maintenance` et la collecte CI
  doivent attendre plusieurs fichiers HTML.
- **Délimiteur `__`** (double) entre les champs du dossier : volontaire — les champs contiennent des `_`
  (noms de méthodes de test ; timestamp `yyyy-MM-dd_HH-mm-ss`), un simple `_` rendrait le parsing ambigu.
- **Répertoire** réglable par `qa.failure.artefacts.outputDir` (cf. D16) ; défaut `target/qa-results`
  (sous `target/` → supprimé par `mvn clean` ; le pointer ailleurs pour persister).
- *Étape 8* : sanitization du nom de step pour un nom de fichier `.html` valide.

## D9 — Auto-correction : agent autonome `qa-maintenance`

L'auto-correction est un **agent** (comportement orchestré + état persistant), pas une simple skill.
Il consomme les skills `auto-fix-failed-test`, `failure-classification`, `maintenance-run-tracking`,
`serenity-reporting-triage`, `maven-local-run-debug`.

**Règle absolue** : l'agent ne corrige **que** le cas « locator obsolète ». Toutes les autres causes
donnent lieu à un **rapport**, jamais à une correction silencieuse. Analyse **obligatoire** avant toute
proposition (log + HTML + **toutes** les steps du test).

## D10 — PR : phase 1 = branche + commit + push

L'agent prépare **branche + commit + push** selon le Git flow, mais ne crée **pas** encore la PR/MR
automatiquement (phase ultérieure).

## D11 — Supports de présentation

PPT et supports de formation livrés en **Markdown (Marp)**, convertibles en `.pptx`.
Le Git flow est documenté en Markdown pour être consommable par l'agent.

## D12 — Gestion des secrets : interface neutre + impl CyberArk

- **Encapsulation par interface neutre** (règle D5) pour anticiper un changement d'outil de gestion
  des secrets sans impacter les projets appelants :
  - `interface SecretManager` — contrat **neutre** : `Secret getSecret(String name)` (nom logique,
    cas courant) et `Secret getSecret(String safe, String object)` (cas multi-coffre piloté depuis le
    code). Seule dépendance des projets appelants ; retourne un `Secret` (contrat de valeur sensible,
    masquage implémenté en étape 7), jamais un `String` nu.
  - `CyberArkApiClient implements SecretManager` — implémentation concrète : reconstruction de l'URL
    de l'API REST CyberArk à partir des paramètres, appel HTTP, extraction du mot de passe de la
    charge JSON retournée.
  - Les **coordonnées d'infrastructure** du fournisseur (CyberArk AppID, Safe, Folder...) sont de la
    **configuration** (`serenity.conf`, D19), résolues par l'implémentation : le test ne fournit que ce
    qui **identifie** le secret voulu (un `name`, ou un couple `safe`/`object`).
- Le contrat de l'interface reste **neutre** : aucun type spécifique au fournisseur dans sa signature
  (sinon CyberArk fuirait dans le contrat).

> **Mise à jour (étape 6)** : l'**objet requête** neutre initialement envisagé (`SecretRequest`, et un
> `CyberArkRequest` concret côté impl) est **abandonné**. Identifier un secret par un `name` logique (ou
> un couple `safe`/`object`) suffit ; les coordonnées d'infrastructure étant de la configuration (D19),
> un type requête n'apportait qu'une indirection sans valeur. `SecretRequest` a été supprimée.
- **Convention de nommage (état de l'art Java / Selenium / Serenity / JDK)** :
  - **Interface** : **aucun marqueur** (ni préfixe `I`, ni suffixe `Interface`). Elle porte le nom du
    concept pur. Réfs : `WebDriver`, `WebElement` (Selenium), `List`, `Map` (JDK), `DataFileManager` (socle).
    Le préfixe `I` est une convention C#/.NET, **pas** Java.
  - **Classe abstraite** : **préfixe `Abstract`** (`AbstractDataFileManager`, `AbstractList`, `AbstractSyncManager`).
  - **Implémentation** : nom **descriptif/spécifique** par son rôle réel (`CyberArkApiClient`,
    `CsvFileReaderWriter`, `ExcelFileReaderWriter`, `ChromeDriver`).
  - **Ne pas répéter le suffixe thématique de l'interface dans les impls** : le suffixe (`...Manager`)
    marque la **thématique** et reste sur l'interface ; l'impl porte **son propre rôle**
    (`ReaderWriter`, `ApiClient`, ...). Ex. interface `DataFileManager` → impls `ExcelFileReaderWriter` /
    `CsvFileReaderWriter` ; interface `SecretManager` → impl `CyberArkApiClient`. On évite
    `XxxManager` → `YyyManager` redondant.
  - **Suffixe `ApiClient` (pas `Client` seul)** pour les consommateurs d'API distantes
    (`CyberArkApiClient`, `AlmApiClient`) : « Client » seul peut s'entendre comme le côté client
    de l'application (UI) ; `ApiClient` dit exactement ce que fait la classe — consommer l'API
    de l'outil. Précédents : `ApiClient` est le nom standard des classes générées par
    OpenAPI/Swagger, convention répandue côté Java.
  - Lisibilité du type assurée par la paire concept/impl : `SecretManager` (contrat) vs `CyberArkApiClient` (impl).
  - **Pas de suffixe `Impl`** : l'implémentation est nommée par **ce qui la spécialise** (outil/format/navigateur),
    pas par le mot `Impl` (pis-aller à éviter). `CyberArkApiClient` joue le rôle d'`Impl` mais en plus parlant.
    Cas piège : quand l'interface s'appelle déjà `XxxManager`, l'impl prend un **nom de rôle propre**
    (`ApiClient`, `ReaderWriter`, ...), jamais `XxxManagerImpl` ni `XxxManager` répété.
  - **`Strategy` : seulement si c'est vraiment un pattern Strategy** = N implémentations interchangeables
    choisies **au runtime** pour faire la même chose (ex. CyberArk **ou** vault local **ou** env var
    sélectionnés dynamiquement → `SecretRetrievalStrategy` + `CyberArkStrategy` / `EnvVarStrategy`).
    Tant qu'il n'y a **qu'une seule** source prévue (cas actuel), ce n'est PAS un Strategy : on reste
    sur `SecretManager` (interface) + `CyberArkApiClient` (impl).
- Bénéfice : remplacer CyberArk = nouvelle impl + 1 ligne d'injection, **zéro changement** dans les appelants.
- Tests d'intégration manuels déjà faits → mécanisme connu comme fonctionnel ; reste à industrialiser proprement.
- **Squelettes créés** : `SecretManager` (interface publique, package `secret`) + `CyberArkApiClient`
  (impl package-private, même package) + **`SecretManagers`** (factory publique), cf. D15. Le consommateur
  obtient le manager via `SecretManagers.get()` (tenu une fois) puis `secrets.getSecret("…")` — il ne
  nomme jamais l'outil. Méthode **neutre** (`get()`, pas `cyberArk()`) : l'outil est de la config (D19).
- **Aucune implémentation pour l'instant** (phase backlog / nommage).

### Format de masquage du type `Secret` (acté étape 6 — contrat de sortie versionné)

Le rendu masqué est **figé** ; toute modification ultérieure est un **breaking change** (même statut
que le contrat de sortie `KO__`, cf. D16) :

**Amendement pré-1.0 du 2026-12-14.** Pour un secret de deux points de code Unicode ou moins, le préfixe visible est supprimé. La longueur et le condensat tronqué restent visibles. Éviter les secrets courts, faciles à deviner.

- `masked()` / `toString()` → **2 premiers caractères en clair** + **une étoile par caractère masqué**
  (`longueur − 2` étoiles → la **longueur du secret est volontairement révélée**) + **16 hexa (8 octets
  de tête) du SHA-256** de la valeur. Ex. (secret de 8 caractères) `Bo****** (sha256:0a1b2c3d4e5f6a7b)`.
  *(Amendé le 2026-06-25 : le « masque fixe » initial est remplacé par un masque proportionnel à la
  longueur — justification dans la décision de sécurité ci-dessous.)*
- `sha256Prefix()` → les **16 hexa** seuls — pour **comparer** deux secrets sans les révéler.
- **Décision de sécurité assumée** : révéler les **2 premiers caractères** **et la longueur** (via le
  nombre d'étoiles) est un compromis **accepté**. Justification : périmètre **de test** uniquement, secrets
  gérés par **CyberArk avec rotation** organisée → la fuite de la longueur d'un mot de passe est **sans
  impact opérationnel**, et le rendu reste lisible pour le diagnostic à l'œil. La comparaison stricte passe
  de toute façon par le préfixe SHA-256, jamais par les caractères visibles. Masquage **implémenté à
  l'étape 7**.

## D13 — Remontée des résultats dans ALM (à venir)

- **Interface neutre** (même principe que D12) : `interface ReportingManager` — contrat de remontée
  des résultats vers un outil de gestion de tests, seule dépendance des appelants.
- `AlmApiClient implements ReportingManager` — implémentation concrète qui pousse les résultats
  dans **ALM (OpenText/HP ALM)** via son **API REST**. Changer d'outil de reporting = nouvelle
  impl, zéro changement chez les appelants.
- **Ne pas réinventer les annotations** : réutiliser les métadonnées **Serenity** existantes pour porter
  le mapping cas de test ↔ ALM, en priorité **`@WithTag`** (ex. `@WithTag("alm.testId:1042")`),
  lues par réflexion (`TestAnnotations`). `@Title` complète si besoin.
- Version ALM cible : **24** (implémentation basée sur la **doc technique de la version 24**). Choix
  assumé : suffisamment récente pour qu'il n'y ait **pas de rupture majeure** avec les versions 25/26,
  sans être la toute dernière. (Remplace l'estimation initiale ~18.4.)
- **Squelettes créés** : `ReportingManager` + `AlmApiClient` + `TestExecutionReport` + `ExecutionStatus`,
  tous **package-private** dans le package `reporting` (cf. **Activation AUTO** ci-dessous) — remplacent la classe unique
  `AlmReportingManager` qui mariait l'outil au concept. `ReportingManager` reste le **seam de swap**
  (ALM → autre), désormais interne.

### Activation AUTO — reporting invisible du consommateur (acté étape 6)

La remontée est **automatique**, comme la capture d'échec : un **listener interne** du socle
(`TestExecutionListener` JUnit, même mécanisme que `failure`) appelle `publishStart` au **début** et
`publishEnd` à la **fin** de chaque test. **Le consommateur ne fait que** poser `@WithTag` + configurer
`qa.alm.*` — **aucune ligne d'appel, aucune factory**. Conséquence : **tout le domaine reporting est
**package-private** (aucun type d'usage public — cf. D15) ; le consommateur ne référence jamais `ReportingManager` /
`TestExecutionReport` / `ExecutionStatus`.

**Résolution de l'ID ALM depuis `@WithTag` (lu par réflexion) :**
- **aucun** tag `alm.testId` → test **non remonté** (opt-out **silencieux** par test) ;
- **un** tag → remonté pour cet ID ;
- **plusieurs** tags `alm.testId` → le **premier** est retenu (les autres ignorés).

### Mise à jour (étape 6) — API de publication, mapping et authentification

Signatures arrêtées lors de l'écriture des coquilles typées (étape 6).

#### API de publication (deux appels par test, émis par le listener)

- `publishStart(String almTestId)` → appelé en **début de test** ; pousse le statut « In Progress » dans ALM.
- `publishEnd(TestExecutionReport result)` → appelé en **fin de test** (quel que soit le résultat) ; pousse le statut final.

`TestExecutionReport` est un **objet valeur neutre** (package-private, package `reporting`) : `almTestId` (String) + `status` (ExecutionStatus).
Conçu extensible : des champs complémentaires (durée, message d'erreur…) pourront être ajoutés sans rompre la signature de `publishEnd`.

`ExecutionStatus` est une **enum maison** (package-private, package `reporting`) : `IN_PROGRESS`, `PASSED`, `FAILED`.

#### Clé de maintenance

`qa.reporting.enabled` (défaut `true`). Mettre à `false` dans `serenity.conf` pour désactiver sans toucher au code (même principe que `qa.failure.artefacts.enabled`, D16).

#### Mapping test ↔ ALM (deux modes alternatifs)

La résolution de l'identifiant ALM est **interne à `AlmApiClient`** ; le code de test ne manipule jamais de coordonnées ALM brutes.

- **Mode annotation** (`@WithTag("alm.testId:1042")`) : lu par réflexion (`TestAnnotations` Serenity). Suffisant si l'ID seul identifie le cas de test dans la campagne. À privilégier tant que la structure ALM est simple et stable.
- **Mode fichier** : fichier de mapping externe. **Format** : un **mapping pur et simple à deux colonnes** — l'**adresse complète du test côté Serenity** (identité qualifiée du cas de test) en face de l'**adresse complète de l'instance de test côté ALM** (dans le scénario de test). Une ligne = une correspondance. Seul reste à figer à l'**étape 8** le **nom des colonnes** (le fonctionnement, lui, est arrêté). Privilégié quand les coordonnées sont multiples ou fréquemment changeantes (pas de recompilation).

Les deux modes sont **alternatifs** (ni complémentaires, ni en surcharge). Le choix est piloté par la configuration. Un outil de génération du fichier de mapping sera produit si la structure ALM impose ce mode de façon systématique.

> **`@AlmTest` maison non retenue** : le couple annotation/fichier couvre tous les cas identifiés.
> La décision initiale (« créer `@AlmTest` uniquement si `@WithTag` est trop limité ») est close dans ce sens.

#### Coordonnées ALM (répartition)

Deux profils, selon l'organisation des campagnes ALM :

| Profil | Coordonnées globales (`serenity.conf`) | Par test (annotation ou fichier) |
|---|---|---|
| **Défaut** (campagnes par application) | domain, project, test plan, test set | test instance ID uniquement |
| **Tout fichier** (campagnes par thématique) | — | toutes les coordonnées dans le fichier |

Le profil est sélectionné par configuration (`serenity.conf`). En profil « tout fichier », les clés globales `qa.alm.*` sont ignorées.

#### Authentification ALM

- **Login** : clé `qa.alm.login` dans `serenity.conf`.
- **Mot de passe** : récupéré via `SecretManager` (CyberArk) — jamais en clair dans la config.

#### Stateless par publication (D19)

Aucune session ALM partagée entre threads : chaque appel `publishStart`/`publishEnd` ouvre et ferme sa propre session. Garantit la sûreté en exécution parallèle Serenity.

#### Mise à jour (revue externe 2026-07-07) — coût des sessions (C9)

L'authentification ALM (LWSSO + QCSession) est **coûteuse et throttlée** : à 2 publications × N tests en
parallèle, le stateless « une session par appel » risque des timeouts d'auth faisant échouer le
*reporting* de tests pourtant verts. Décision d'implémentation (étape 8) : le **cache de token
thread-safe** — simple note en D19 — devient une **exigence** de `AlmApiClient` ; si la mesure au pilote
(étape 9) reste insuffisante, repli sur une **publication agrégée en fin de run** (un seul batch), au prix
du statut « In Progress » temps réel. Le contrat public (aucun) et les signatures internes ne changent pas.

## D14 — Renommages de classes actés (avant gel de l'API)

Renommages appliqués pendant la phase squelette (coût nul : rien d'implémenté, rien de publié) :

| Avant | Après | Raison |
|---|---|---|
| `Logger` | ~~`QaLogger`~~ **(classe supprimée, cf. ci-dessous)** | renommée pour éviter la collision SLF4J, puis **supprimée** étape 6 (aucune valeur ajoutée vs SLF4J natif) |
| `TestFailManager` | `TestFailureManager` | anglais correct (« failure » = l'échec, « fail » = verbe) |
| `ExcelFileReader` / `CsvFileReader` | `ExcelFileReaderWriter` / `CsvFileReaderWriter` | le contrat `DataFileManager` couvre lecture ET écriture ; un nom `Reader` qui écrit serait trompeur |
| `AlmReportingManager` | `ReportingManager` (interface) + `AlmApiClient` (impl) | l'outil (ALM) fuitait dans le concept (reporting) ; alignement sur le pattern D12 |
| — | `CyberArkApiClient` (au lieu de `CyberArkClient` prévu) | « Client » seul évoque le côté client applicatif (UI) ; `ApiClient` dit le rôle réel : consommer l'API de l'outil |

### Rôle de `QaLogger` → **classe supprimée (étape 6)**

> **`QaLogger` a été supprimée.** La ligne de renommage `Logger → QaLogger` du tableau ci-dessus est
> donc **caduque** (conservée pour l'historique). Récit de la décision, par étapes :

La classe avait été créée comme **façade SLF4J** pour porter trois besoins. Tous ont disparu un par un :

1. **Buffer `ThreadLocal` / « rejouer les steps »** pour bâtir `FAIL_`/`ERROR_` → **abandonné** :
   Serenity expose déjà nativement `StepEventBus.getBaseStepListener().getCurrentTestOutcome()` →
   `TestOutcome.getTestSteps()` (historique) et `TestStep.getException()`/`getErrorMessage()` (erreur).
   `TestFailureManager` lit **directement** ces structures (même principe que la réutilisation de
   `WebElementFacade`). Pas de buffer maison.
2. **Masquage des secrets** → **déplacé** : porté par **prévention à la source** via le type
   `Secret` (package `secret`, signatures posées ; masquage implémenté en étape 7) + application
   du masquage par `TestFailureManager` à la sérialisation des `TestStep`. Plus besoin d'un point
   d'interception dans un logger.
3. **Log d'action de synchro en live** (dernier rôle restant) → ne justifie **pas** une classe : une
   façade qui ne fait que ré-exposer `LoggerFactory.getLogger(...)` + les niveaux SLF4J est de la
   **réinvention**. `WebSync`/`MobileSync` loggent leurs actions via un **`org.slf4j.Logger` natif**.

**Où vivent les éléments conservés** : le **namespace de log stable « qa »** (D17) et la **clé de
niveau `qa.logger.level`** (défaut `WARN`, discret pour ne pas polluer Serenity) sont désormais portés
par **`LogbackConfigurator`** (package `log`) et le `logback-socle.xml` — **valeurs par défaut au
socle, surchargeables par projet** via un `logback.xml` local (D16-bis). Aucune façade publique de log.

> **Uniformité du format / console** : assurée par la config Logback partagée (`LogbackConfigurator`),
> jamais par une classe maison. Sans les besoins initiaux (log d'action réglable + masquage), désormais
> tous disparus, `QaLogger` n'a plus de raison d'être : on utilise **SLF4J directement**.

## D15 — Convention de visibilité : un package par fonctionnalité, frontière portée par les modificateurs Java (roadmap étape 1)

Frontière entre le **contrat public** (consommé par les ~17 projets) et l'**interne** (impls, moteurs).

> **Réécrite le 2026-10-17** (branche `feature/package-by-feature`, avant la 1.0.0). La convention d'origine
> séparait le code **par visibilité** (`com.example.qa.api.<domaine>` / `com.example.qa.internal.<domaine>`).
> Or deux packages ne se voient qu'à travers des types `public` : tout ce qui vivait dans `internal`
> **devait** être `public`, donc importable par un consommateur ; seule la convention (et un outil encore
> à venir) protégeait la frontière. Le socle est désormais organisé **par fonctionnalité** : la façade et
> ses implémentations vivent dans le **même package**, ce qui permet de rendre les implémentations
> **package-private** — le **compilateur** interdit alors au consommateur de les référencer.

### Choix actés (arbitrage utilisateur)

- **Mécanisme** : un package par fonctionnalité, `com.example.qa.<fonctionnalité>` (`sync`, `page`, `data`,
  `secret`, `reporting`, `failure`, `log`), plus la **racine** `com.example.qa` pour `QaToolkitException`.
  Il n'y a **plus** de niveau `api` / `internal` : la frontière public / interne est portée par les
  **modificateurs Java** (`public`, package-private, `final`, `sealed`), pas par le nom du package.
- **Pas de JPMS** : les 17 projets et Serenity/Selenium ne sont pas modulaires, et un `module-info` serait
  ignoré sur le classpath (Surefire). La protection repose donc sur le compilateur (modificateurs), complétée
  par des outils (japicmp pour le périmètre contractuel — roadmap étape 10 ; ArchUnit possible).
- **Extension** : les consommateurs **utilisent** surtout ; l'extension est rare et encadrée. Les classes
  `Abstract*` et les moteurs **ne sont PAS du SPI public** → package-private.
- **Implémentations** : **cachées derrière une factory** quand un point d'entrée public est nécessaire
  (`DataFiles` pour `data`, `SecretManagers` pour `secret`). Le consommateur dépend des **interfaces** et
  des **façades**, jamais des impls concrètes.
- **Nommage** : pas de package `spi`, ni `api`, ni `internal`. Le nom d'un package dit **ce qu'il fait**.
- **Exceptions réparties par fonctionnalité** (`SyncException` dans `sync`, `SecretException` dans `secret`,
  etc.), la racine `QaToolkitException` à la racine `com.example.qa` : c'est ce qui permet de rendre les
  **constructeurs des sous-types package-private** (cf. D18).
- **Soft-assert fusionné dans `sync`** : `SoftAssertions` et `SoftAssertionExtension` rejoignent `sync`
  (seuls les `should…` de la synchro alimentent le collecteur), ce qui rend `SoftAssertions`
  package-private. Aucune solution existante ne remplace cette implémentation (cf. D22-bis).

### Grille de visibilité (règle appliquée à chaque type)

| Cas | Modificateurs | Exemples |
|---|---|---|
| Contrat manipulé par le consommateur (façade, interface, valeur, factory, énum de paramètre, classe de base à hériter) | `public` | `WebSync`, `DataFileManager`, `DataFiles`, `Secret`, `SyncTimeout`, `QaPageObject` |
| Implémentation, moteur, code commun, énumération de diagnostic | **package-private** (+ `final` quand aucune extension n'est prévue) | `AbstractSyncManager`, `SyncCondition`, `CyberArkApiClient`, `AlmApiClient`, `CsvFileReaderWriter` |
| Classe chargée par **ServiceLoader** (listener, extension, `Configurator`) | `public final` — ServiceLoader exige une classe `public` à constructeur public sans argument ; `final` + membres utilitaires package-private la rendent inexploitable | `TestFailureManager`, `RawDomCaptureListener`, `SoftAssertionExtension`, `LogbackConfigurator` |
| Exception de domaine | `public final`, constructeurs **package-private** : le consommateur l'**attrape**, seul le socle la **lève** | `SyncException`, `DataFileException`, `SecretException`, `ReportingException` |
| Racine d'exceptions | `public abstract`, constructeurs `protected` | `QaToolkitException` |
| Hiérarchie fermée interne | `sealed … permits` (voir ci-dessous) | `AbstractDataFileManager` |

**Où `sealed` et où pas.** Hors module nommé (JPMS), `sealed` impose que toutes les sous-classes autorisées
soient dans **le même package** que leur parent. Conséquences actées :

- **`AbstractDataFileManager` est `sealed … permits CsvFileReaderWriter, ExcelFileReaderWriter`** : tout est
  package-private et le compilateur garantit qu'il n'existe que ces deux formats ; en ajouter un = une
  ligne dans `permits`.
- **`AbstractSyncManager` n'est pas `sealed`** : son verrouillage est déjà assuré par le package-private
  (et les façades `WebSync` / `MobileSync` sont `final`) ; `sealed … permits` n'ajouterait rien.
- **Les interfaces publiques (`DataFileManager`, `SecretManager`) ne sont pas `sealed`** : le consommateur
  doit pouvoir écrire une doublure (mock ou faux `SecretManager`) pour tester sans CyberArk.
- **`QaToolkitException` n'est pas `sealed`** : ses sous-types sont répartis dans leurs fonctionnalités.

### Classement des types

| Type | Package | Visibilité | Pourquoi |
|---|---|---|---|
| `QaToolkitException` | `com.example.qa` (racine) | `public abstract`, constructeurs `protected` | racine de la hiérarchie d'erreurs (D18) : un seul `catch` l'attrape ; le consommateur ne l'instancie ni ne la lève |
| `WebSync`, `MobileSync` | `sync` | `public final` | types **déclarés** dans les PageObjects consommateurs ; non extensibles (cf. « Frontière `sync` », ci-dessous) |
| `SwipeDirection`, `SyncTimeout` | `sync` | `public enum` | types de paramètre et profils de timeout |
| `SyncException` | `sync` | `public final`, constructeurs package-private | erreur de synchro attrapable, levée par le seul socle |
| `AbstractSyncManager` | `sync` | package-private `abstract` | moteur commun ; ses méthodes **publiques** sont héritées par `WebSync`/`MobileSync` (exception explicite, ci-dessous) |
| `SyncCondition` | `sync` | package-private `enum` | diagnostic actif au timeout |
| `SoftAssertions` | `sync` | package-private `final` | collecteur `ThreadLocal` + point d'entrée `check()` des `should…` (cf. D22-bis) |
| `SoftAssertionExtension` | `sync` | `public final` | extension Jupiter auto-découverte (`AfterTestExecutionCallback`, cf. D22-bis) qui draine le collecteur et **fait échouer** le test en mode soft ; jamais référencée par le consommateur |
| `QaPageObject` | `page` | `public abstract` | **classe de base des PageObjects consommateurs** (2026-08-03) : étend `PageObject` (Serenity), expose `web` (profil `MEDIUM`) + `web(SyncTimeout)`. Type **explicitement destiné à l'héritage** — seule exception à « pas d'extension prévue » (cf. ci-dessous) |
| `DataFileManager` | `data` | `public interface` | contrat |
| `DataFiles` | `data` | `public final` | **factory publique** : seul accès aux impls |
| `DataFileException` | `data` | `public final`, constructeurs package-private | |
| `AbstractDataFileManager` | `data` | package-private `abstract sealed` | code commun ; permits `CsvFileReaderWriter`, `ExcelFileReaderWriter` |
| `ExcelFileReaderWriter`, `CsvFileReaderWriter` | `data` | package-private `final` | impls, instanciées par `DataFiles` uniquement |
| `SecretManager` | `secret` | `public interface` | contrat |
| `SecretManagers` | `secret` | `public final` | **factory publique** : seul accès au `SecretManager`, cache `CyberArkApiClient` (idiome JDK `Executors`) |
| `Secret` | `secret` | `public final` | type « valeur sensible » manipulé par le consommateur ; **masquage implémenté** (étape 7, format D12, `SecretMaskingTest`) |
| `SecretException` | `secret` | `public final`, constructeurs package-private | |
| `CyberArkApiClient` | `secret` | package-private `final` | impl cachée derrière `SecretManager` |
| `ReportingManager`, `TestExecutionReport`, `ExecutionStatus` | `reporting` | package-private | reporting **AUTO** (listener du socle) → **aucun type d'usage public** ; `ReportingManager` reste le **seam de swap** interne (D13) |
| `AlmApiClient` | `reporting` | package-private `final` | impl cachée derrière `ReportingManager` |
| `ReportingException` | `reporting` | `public final`, constructeurs package-private | |
| `TestFailureManager` | `failure` | `public final` | moteur activé par un **hook natif auto-découvert** (cf. D16) ; **aucune annotation**, jamais référencé par le consommateur ; clés de config et `writeArtefacts` package-private |
| `RawDomCaptureListener` | `failure` | `public final` | `StepListener` Serenity auto-découvert (cf. D16) qui capte le **DOM brut** à l'échec ; jamais référencé par le consommateur |
| `LogbackConfigurator` | `log` | `public final` | mécanisme Logback **auto-activé** (ServiceLoader), jamais référencé par le consommateur (cf. D16-bis) ; constantes package-private |

### Conséquences

- **Factories publiques** — **tranché étape 6** : `DataFiles` pour `data` ; **`SecretManagers`** pour
  `secret`. **Pas de factory `reporting`** : le reporting est **AUTO** (listener du socle, cf. D13) → tous
  ses types sont package-private, le consommateur ne l'instancie jamais.
- Pour `failure`, `log` **et `reporting`** : **ni factory ni type d'usage**. Activation **native**
  (ServiceLoader), invisible du consommateur — cf. **D16** (failure), **D16-bis** (log) et **D13** (reporting).
- `WebSync`/`MobileSync` étendent `AbstractSyncManager` (même package) : le consommateur ne voit que
  `WebSync`.
- **Le compilateur fait respecter la frontière** : importer `CyberArkApiClient`, `CsvFileReaderWriter`,
  `AbstractSyncManager`, `SoftAssertions` ou `ReportingManager` est une **erreur de compilation** côté
  consommateur (« is not public in … ; cannot be accessed from outside package »), de même que
  `new SyncException(…)`. Vérifié le 2026-10-17 sur une classe de test placée dans un package tiers.
- **Limite assumée** (cf. **PA-18**) : le package-private est une protection du
  **compilateur**, non du runtime — un consommateur qui crée **délibérément** une classe dans le package
  `com.example.qa.sync` (split package sur le classpath) ou recourt à la réflexion peut la contourner.
  L'objectif — l'empêcher d'utiliser une implémentation **par inadvertance** (autocomplétion, import
  automatique) et le **forcer** vers la façade — est atteint. Un durcissement existe si besoin (jar
  scellé, `Sealed: true` dans le manifeste), non décidé.
- Le périmètre contractuel = les types `public` du socle (hors classes ServiceLoader) : c'est ce que
  japicmp surveillera (étape 10).

### Frontière `sync` : moteur package-private + surface gelée + façades `final` (acté étape 6 — option A, révisé 2026-10-17)

`WebSync`/`MobileSync` héritent **toute** leur surface commune (actions/lectures/états/attentes par `By`)
d'`AbstractSyncManager`. Choix retenu (option A, après arbitrage) :

- **`AbstractSyncManager` reste un moteur caché** — pas d'interface publique de surface commune.
  Justifié par : **pas d'extension prévue** côté consommateur (utilisation seule) et **pas de besoin de type
  commun** web/mobile (PageObjects séparés par plateforme, état de l'art). L'option B (moteur public)
  exposerait inutilement le moteur ; l'option C (interface ~60 méthodes) ajouterait une surface à maintenir
  en double, sans bénéfice ici. Depuis la réorganisation, il est **package-private** : le consommateur ne
  peut plus le nommer.
- **Ses méthodes publiques font partie du contrat gelé** : leur retrait ou modification casserait les 17
  projets. C'est une **exception explicite à « package-private = libre de changer »** pour ces seules
  méthodes. Conséquence mécanique : comme le parent n'est pas `public`, javac génère dans `WebSync.class`
  et `MobileSync.class` une **méthode de pont publique (synthétique)** pour chaque méthode publique
  héritée (vérifié sur `click`) — ces méthodes **deviennent donc visibles** dans les class files des
  façades (cf. C7, ci-dessous).
- **Membres `protected` du moteur retirés** (arbitrage 2026-10-17) : `fluentWait`, `query`, `act`,
  `actRaw`, `currentDriver`, `tryAssert` et les constructeurs `AbstractSyncManager(…)` /
  `WebSync(AbstractSyncManager, By)` / `MobileSync(AbstractSyncManager, By)` passent en package-private.
  Ils manipulent `WebElementFacade` / `WebElement` : les laisser `protected` aurait fait entrer ces types
  Selenium / Serenity dans le contrat gelé (fuite du no-leak, D3). Les façades étant `final`, plus aucune
  sous-classe consommatrice ne pouvait de toute façon s'en servir.
- **Façades `final`, pas de surcharge de secours** (arbitrage 2026-10-17) : `WebSync` et `MobileSync` sont
  `final`. Le socle est livré **recetté** par `qa-test` (décisions et SFD vérifiés) : un défaut se corrige
  **dans le socle**, jamais par une surcharge côté projet. Le mécanisme de surcharge par sous-classe prévu
  à l'origine par D15 (étape 6, dit « échappatoire ») est **abandonné** : il aurait remplacé le
  comportement d'une méthode pour **tous** ses appels dans le projet (granularité trop grossière), et ne
  se serait pas propagé aux vues `within`, qui sont des instances de base. Le besoin réel — une action
  native Selenium sans effet dans une page pilotée par JavaScript — est traité par des **actions
  explicites exécutées en JavaScript** (clic, saisie), cf. D3 et BF-SYNC-17. Rendre une classe `final`
  après la 1.0.0 serait un breaking change : c'est donc fait avant.

### `QaPageObject` — classe de base publique destinée à l'héritage (2026-08-03)

Ajout d'un domaine **`page`** portant un unique type, `QaPageObject`, dont les projets consommateurs
**héritent** pour leurs Page Objects. Il expose le champ `web` (profil `MEDIUM`) et la méthode
`web(SyncTimeout)`.

- **Exception assumée à « l'extension n'est pas un cas d'usage de premier plan »** : ici l'héritage **est**
  le mode d'emploi. Elle ne contredit pas la règle — celle-ci visait les **moteurs** (`Abstract*`), qui
  restent package-private et non extensibles.
- **Aucun héritage perdu** : les Page Objects étendent **déjà** `PageObject` (Serenity) ; on substitue
  simplement la classe de base. `QaPageObject` en hérite, donc navigation (`open()`, `@DefaultUrl`) et
  outillage Serenity restent disponibles à l'identique.
- **Pourquoi un champ `final` est correct** : `WebSync` ne mémorise **aucun** driver (son état se limite au
  profil et au contexte `within`) ; le driver est résolu **à chaque appel** sur le thread courant. Une page
  peut donc être construite avant l'ouverture du navigateur — l'initialisation paresseuse défensive
  observée chez les consommateurs est **inutile**.
- **Le profil ne se « change » pas** : `web(SyncTimeout.LONG)` renvoie une **instance distincte et
  immuable**, sans modifier `web`. Pas de mode à réarmer, pas d'effet de bord, et le profil se lit au point
  d'appel : `web(SyncTimeout.LONG).within(LIGNE).click(DETAIL)`.
- **Pas de piège de l'oubli (≠ D16)** : sans l'héritage, `web` n'existe pas → **erreur de compilation**.
  L'omission est bruyante, contrairement à une annotation oubliée qui ne produirait rien en silence.
- **Limite** : `PageObject` continue d'exposer `$()`/`find()`/`element()`, qui court-circuitent la synchro
  du socle. La classe rend le bon geste gratuit, elle ne l'impose pas ; la détection relève d'une règle
  ArchUnit (cf. **PA-17**).
- **Conséquence contrat** : type **public** → entre dans le périmètre gelé et japicmp (étape 10). Ajout
  non-breaking, décidé **avant** la 1.0.0 pour ne pas élargir l'API après release.

### Mise à jour (revue externe 2026-07-07, révisée 2026-10-17) — mécanique du japicmp « élargi » (C7)

Le garde-fou « élargi » ci-dessus avait un **piège mécanique** : japicmp compare des **class files**, et
les méthodes héritées **n'apparaissaient pas** dans `WebSync.class`/`MobileSync.class`. Avec l'ancienne
organisation (moteur dans un package `internal` mais `public`), un filtre d'inclusion `api.*` rendait donc
**invisible** un retrait de méthode publique dans `AbstractSyncManager` — tout en cassant les 17 projets.

**La réorganisation change la donne** : le moteur étant package-private, javac recopie ses méthodes
publiques dans `WebSync.class` / `MobileSync.class` sous forme de méthodes de pont **synthétiques**
(cf. ci-dessus). Un retrait dans le moteur devient donc visible dans les class files des façades.
Conséquence actée pour l'étape 10 :

- le périmètre japicmp est défini **sur les types publics du socle** (et non sur un filtre de nom de
  package) ;
- japicmp **exclut par défaut les membres synthétiques** : il faut activer l'option `includeSynthetic` du
  plugin, et **valider sur un cas réel** (retrait volontaire d'une méthode publique d'`AbstractSyncManager`
  → le build doit échouer) avant de s'y fier ;
- repli si la validation échoue : inclure **explicitement** `AbstractSyncManager` dans le périmètre, ou
  filtrer par **annotation** (`@PublicApi` maison posée sur les types du contrat).

## D16 — Capture d'échec : activation native + artefacts écrits par le socle (roadmap étape 6)

Comment `TestFailureManager` (package `failure`) est **déclenché**, **qui porte quelle
part de la mécanique**, et **comment le consommateur le règle**. **Implémenté** (étape 8) : activation
native + écriture des artefacts depuis le `TestOutcome` Serenity + **capture du DOM brut** à l'échec
(cf. sous-sections ci-dessous, mises à jour au fil de l'implémentation).

### Activation : native et invisible (option A, sans annotation)

- Le hook s'active par la **seule présence du jar** `qa-socle` au classpath, via le **ServiceLoader de
  JUnit Platform** : le jar livre un `META-INF/services/org.junit.platform.launcher.TestExecutionListener`
  déclarant **`TestFailureManager`** (package `failure`), qui **implémente lui-même**
  `TestExecutionListener` (hook + écriture en une seule classe simple). Le `Launcher` JUnit
  auto-enregistre ce listener — c'est le moteur que **Surefire** lance à chaque `mvn test`/`verify`
  (local et CI), et c'est exactement ainsi que **serenity-junit5** s'active lui-même.
  - ✅ **Mise à jour (confirmé empiriquement via le projet consommateur `qa-test`)** : Serenity **découvre
    bien** un `StepListener` déclaré en `META-INF/services/net.thucydides.model.steps.StepListener` par la
    seule présence du jar. La « correction » antérieure de D16 (qui affirmait l'inverse, sur la foi d'une
    lecture statique) est donc **caduque** : à l'exécution, le DOM brut est effectivement capté. **Deux**
    services sont ainsi auto-découverts par la présence du jar `qa-socle` : le `TestExecutionListener`
    **JUnit Platform** (`TestFailureManager`, qui écrit les artefacts dans `executionFinished`) **et** le
    `StepListener` **Serenity** (`RawDomCaptureListener`, qui capte le DOM brut à l'échec — cf. sous-section
    « Source du dump HTML » ci-dessous). Les deux restent invisibles du consommateur (classes `public final` imposées par ServiceLoader, membres utilitaires package-private), sans annotation ni import côté
    consommateur.
  - À la fin d'un test (`executionFinished`), `TestFailureManager` lit le résultat et, **uniquement en cas d'échec**,
    récupère le `TestOutcome` Serenity
    (`StepEventBus.getEventBus().getBaseStepListener().getCurrentTestOutcome()` → steps + exception)
    puis délègue à `TestFailureManager#writeArtefacts`. *(Instant de lecture **validé le 2026-06-25**
    (spike) : `executionFinished` convient — le `TestOutcome` y est lisible (steps + cause), sur le thread
    du test, **y compris en parallèle**. Cf. **D22-bis**.)*
- **Rejet explicite de l'option annotation** (ex. `@ExtendWith(QaFailureExtension.class)`) : une
  annotation **oubliée** dans un projet ne produirait **aucun artefact, sans erreur** → personne ne
  comprendrait l'absence des fichiers de sortie. L'activation automatique supprime ce piège.
- Conséquence : **aucun type public**, **aucune annotation**, **aucun `import`** côté consommateur.
  `TestFailureManager` et son listener sont des classes `public final` (ServiceLoader l'impose) jamais référencées par le consommateur (cohérent avec D15).

### Source du dump HTML : DOM brut capté à l'échec (capture « option A »)

> Mise à jour issue du retour terrain `qa-test`. **Ne pas confondre** avec l'« option A » de l'activation
> ci-dessus (native, sans annotation) : il s'agit ici du choix de **source** pour le fichier HTML (A/B/C).

- **Problème constaté** : `ScreenshotAndHtmlSource.getHtmlSource()` (lu dans `executionFinished`) pointe sur
  la **vue « rapport » de Serenity** — un markup **HTML-échappé** dans un `<pre><code class='language-html'>`
  destiné à Prism.js. Ouvert seul dans un navigateur, on voit le **texte du markup**, pas la page rendue
  (les assets `prism/*` relatifs manquent).
- **Choix retenu — option A (DOM brut, recommandée)** : capter `driver.getPageSource()` **au moment précis
  de l'échec de la step** (`stepFailed`), tant que le **driver est encore vivant** — il l'est pendant
  l'exécution, plus forcément dans `executionFinished`. Porté par **`RawDomCaptureListener`** (un
  `StepListener` Serenity, package `failure`), qui mémorise **une capture par step en échec** (nom de la
  step tel que l'affiche Serenity + DOM), dans l'ordre, dans un `ThreadLocal` (un par thread de test → sûr
  en parallèle). `TestFailureManager`, dans `executionFinished` (même thread, D22-bis), **consomme** ces
  captures via `consumeCapturedDoms()` (lecture + purge, pas de fuite inter-tests).
- **Repli — option C** : si aucun DOM brut n'a été capté (driver absent/fermé, capture en échec), on
  retombe sur la **source HTML stockée par Serenity** pour la feuille KO (vue Prism échappée). Robuste par
  construction : la capture ne lève jamais, elle se contente de ne rien mémoriser.
- *(Option B — capter le DOM directement dans la couche d'extraction de `executionFinished` — écartée : le
  driver y est souvent déjà fermé ; A garantit un DOM rendable.)*
- **Nommage des fichiers** : chaque capture porte le nom de **sa** step en échec, la feuille où l'échec
  s'est produit (en mode soft, la sous-étape de vérification, D22-bis), pas la step parente vers laquelle
  il s'est propagé. Le repli option C prend la **feuille KO** (`failingLeaf` : dernière feuille en échec de
  l'ordre aplati).
- **`sanitize`** : les accents sont **translittérés** (décomposition NFD + suppression des diacritiques :
  `é→e`, `à→a`…), apostrophes/guillemets supprimés, le résidu non sûr réduit à `_` — `Vérifier qu'on a
  réussi` → `Verifier_quon_a_reussi` (et non plus `V_rifier…`).

### Répartition de la mécanique (la classe ne porte PAS tout)

On s'appuie au maximum sur ce qui existe **nativement** dans la stack ; `TestFailureManager` reste un
**orchestrateur mince**.

| Responsabilité | Porté par | Pourquoi |
|---|---|---|
| Exécution, répertoire de travail, propriétés système, parallélisme | **Maven Surefire** | c'est lui qui lance les tests et fixe l'environnement |
| Détection de l'échec + collecte des steps + nommage du dossier `KO__` + écriture | **`TestFailureManager`** (mince) | logique spécifique au socle, non couverte nativement |
| Capture du **DOM brut** au moment de chaque échec de step (driver vivant), mémorisé en `ThreadLocal` | **`RawDomCaptureListener`** (`StepListener` Serenity) | le DOM rendable n'est disponible qu'au `stepFailed`, avant fermeture du driver (option A) |
| Écriture de `ERROR.log` / `FAIL.log` / dumps HTML, format et séparation des contenus | **`TestFailureManager` en Java** | contrat de sortie identique sur les 17 projets, indépendant d'un `logback.xml` local |
| Historique des steps + erreur (source de `FAIL.log`/`ERROR.log`) | **Serenity** (`TestOutcome`/`TestStep`) | déjà fourni nativement — lu par `TestFailureManager`, pas de buffer maison (cf. D14 corrigé) |
| Log live pendant le run | **Logback** | rôle natif du logging ; le default socle est porté par `LogbackConfigurator` / D16-bis |

> Principe : tout ce qui est **déjà fourni nativement** (cycle de test Serenity, lancement Surefire,
> log live Logback) est réutilisé. Le socle code uniquement le contrat spécifique : dossier `KO__`,
> fichiers, format stable, masquage et dumps HTML.

### Paramétrage par le consommateur (clés + valeurs par défaut)

Le hook lit des **clés de configuration** depuis **`serenity.conf`** ou les **system properties**
(priorité property > conf > défaut). **Toutes ont une valeur par défaut** → si le consommateur ne
configure rien, ça marche. Noms **figés** (étape 6, cf. constantes `TestFailureManager`) :

| Clé | Rôle | Défaut |
|---|---|---|
| `qa.failure.artefacts.enabled` | produire / non les artefacts d'échec (opt-out global) | `true` |
| `qa.failure.artefacts.outputDir` | racine des dossiers de résultats | `target/qa-results` |
| `qa.failure.artefacts.dumpHtml` | produire ou non les dumps HTML des steps en erreur | `true` |

> **Noms figés** dans `TestFailureManager` (constantes `ENABLED_KEY`, `OUTPUT_DIR_KEY`, `DUMP_HTML_KEY`
> + leurs `*_DEFAULT`), unifiés sous le préfixe **`qa.failure.artefacts.*`** (`failure` = contexte « sur
> échec », `artefacts` = la production gérée ; leaf `.enabled` parallèle à `qa.reporting.enabled`).
> **`{ENV}` du nommage `KO__` n'est PAS une clé du socle** : il est lu de l'**environnement Serenity
> actif** (propriété `environment`, D19) — source unique, pas de double définition (sinon divergence si
> modifié à deux endroits).

> L'**opt-out** (`qa.failure.artefacts.enabled=false`) est l'échappatoire pour un projet qui ne veut pas
> du mécanisme, sans toucher au code — il remplace le « ne pas mettre l'annotation » de l'option B.

### Contrat de SORTIE = second contrat versionné (⚠️)

L'emplacement, le **nommage** (`KO__{ENV}__{Test}__{ts}/`) et les **fichiers** (cf. D8) forment un
**contrat à part entière**, car l'**agent `qa-maintenance`** et la **récupération d'artefacts CI** en
dépendent. Donc :

- l'**implémentation interne** de `TestFailureManager` peut changer librement (zéro impact
  consommateur, grâce à D15 + activation native) ;
- **mais** changer le **format de sortie** est un **breaking change** (SemVer), même si aucune ligne
  de code consommateur ne change. À traiter comme l'API publique vis-à-vis du garde-fou (étape 10).

### Mise à jour (revue externe 2026-07-07, amendée 2026-07-12) — masquage du DOM brut (étape 7)

Le masquage à la source (`Secret#toString()`) protège les steps Serenity, mais **pas** le dump HTML :
après un `type(By, Secret)`, la valeur en clair peut être **reflétée dans le DOM** (binding
Angular/React fréquent sur l'attribut `value`) et donc dans le fichier `.html` du dossier `KO__`.

**Mécanisme implémenté (2026-07-12)** — remplace le **registre `ThreadLocal` des secrets consommés**
initialement envisagé par la revue externe (écarté : sur-ingénierie pour un cas peu probable, rétention
de valeurs claires en mémoire, couplage `sync → failure`) :

- avant écriture du `.html`, `TestFailureManager#maskPasswordInputs` **masque la `value` de tous les
  champs `<input type="password">`** du DOM capté (étoiles à hauteur de la longueur — révélation de
  longueur déjà assumée par D12 ; guillemets/casse/ordre d'attributs tolérés, traitement best-effort
  par expression régulière) ;
- **aucune modification** de `type(By, Secret)` ni d'aucun autre composant ; **une seule méthode**,
  couverte par `PasswordMaskingTest` (8 cas, « zéro clair » unitaire sur le dump) ;
- **risque résiduel assumé** : un secret reflété **hors** d'un champ password (span, JSON inline,
  état JS sérialisé) n'est pas couvert — cf. `points-attention.md` ;
- la validation « zéro clair » **bout-en-bout** (3 artefacts + console, vrai navigateur) relève du
  projet consommateur dédié (D20), au pilote.

Aucun impact sur l'API publique ni sur le contrat de sortie (le `.html` reste un DOM rendable).

## D6-bis — Versioning : fin de `RELEASE`, Maven Wrapper + Enforcer

**Amende D6** : remplace le mot-clé `RELEASE` par une **version épinglée explicite, bumpée par outil**.

### Rationale

`RELEASE`/`LATEST` sont **dépréciés et supprimés dans Maven 4**. Les utiliser aujourd'hui crée une
bombe à retardement : quand l'org bascule à Maven 4, les 17 consommateurs cassent tous en même temps.
Il faut abandonner `RELEASE` **pendant qu'on choisit le moment**, pas à la date imposée par l'org.

La vraie promesse de D6 n'était pas « zéro modif » (impossible avec reproductibilité), mais
« versioning imposé par le socle, centralisé ». On la tient en passant à une **version épinglée +
montée par outil**, qui est **reproductible, traçable et M4-proof**.

### Décision

- **Abandon de `RELEASE`.**
- **Parent POM version épinglée** : les consommateurs déclarent `<parent>qa-parent</parent>` avec une
  `<version>` explicite (ex. `1.0.0`). Une montée de version du socle = une ligne à changer par projet.
- **Maven Wrapper 3.9.9** : généré via `mvn wrapper:wrapper -Dmaven=3.9.9`. Fichiers `mvnw`/`mvnw.cmd` +
  `.mvn/wrapper/maven-wrapper.properties`. Tous les builds utilisent **exactement** 3.9.9, indépendant
  de Maven global (protège contre divergences et la bascule M4 de l'org).
- **`maven-enforcer-plugin`** dans `qa-parent` (`<build><plugins>`, exécuté par tous) :
  - `requireMavenVersion [3.9.9,5.0.0)` : enforcer la version basse et permettre M4 ;
  - `requireJavaVersion [17,)` : enforcer Java 17 minimum ;
  - `banDynamicVersions` (`allowSnapshots` + `allowRanges`) : bannit les métaversions `RELEASE`/`LATEST`
    (les **seules** supprimées en Maven 4) → réintroduction impossible. Les ranges restent autorisés :
    ils restent valides en Maven 4 et sont imposés transitivement par des tiers (Serenity →
    `io.cucumber:query [12.2.0,13.0.0)`), un ban global serait donc impossible et hors objectif ;
  - `bannedDependencies` : bannir tous les bindings SLF4J sauf Logback (voir D16-bis).

### Workflow de montée de version

Remplace le flottement silencieux de `RELEASE` par :
```bash
mvn versions:update-parent -DnewVersion=X.Y.Z -DgenerateBackupPoms=false
```
ou automatisé via **Renovate/Dependabot** (ouvre PR, CI teste, merge). Bénéfices :
- **Reproductible** : version figée dans git, identique pour tout le monde ;
- **Traçable** : chaque bump est un commit, revertable ;
- **Contrôlé** : montée par repo à ton rythme, pas globale imposée ;
- **M4-safe** : quand l'org bascule, zéro pb (on utilise une version explicite, jamais de métaversion).

### Escape mechanism (hérité de D6)

Si un projet doit rester sur une ancienne version du socle : simple non-merge de la PR de bump ou
`git revert` si déjà merged. C'est mille fois plus clair et traçable que d'inventer un override.

### Mise à jour (revue externe 2026-07-07) — trois points de gouvernance (C10/C12)

- **Mono-jar : arbitrage requis AVANT 1.0.0.** Le ré-export `compile` massif (Selenium, Serenity, POI +
  ooxml + compress, SLF4J/Logback, JUnit) mutualise la **surface CVE** : les projets purement web portent
  POI, et chaque CVE POI force une release du socle + 17 bumps même hors périmètre. Un découpage ultérieur
  (`qa-socle-core` / `qa-socle-data`) serait un **breaking change post-1.0** → à trancher au plus tard à
  l'étape 9/10 (mono-jar assumé ou découpage), **jamais** « au fil de l'eau » après release.
- **Matrice Serenity ↔ Selenium.** `selenium-java` et `serenity-*` sont épinglés **indépendamment** dans
  le Parent POM : toute montée de l'un doit vérifier la matrice de compatibilité de l'autre (sinon conflit
  de classpath silencieux). À intégrer au workflow de bump (Renovate : grouper les deux).
- **Effets de bord de l'héritage `qa-parent`** (à vérifier à l'adoption, contexte Artifactory réel) :
  `distributionManagement` est **hérité** par les consommateurs (ils déploieraient vers les repos du
  socle) ; et la chaîne d'héritage Maven étant unique, un éventuel **parent POM d'entreprise** imposé par
  la DSI doit être chaîné **au-dessus** de `qa-parent` (`<parent>` de `qa-parent`), pas en concurrence.

---

## D16-bis — Logs : socle maîtrise la sortie, le type `Secret` maîtrise le masquage

**Amende D16** : le socle ne délègue *pas* à Logback l'écriture des artefacts d'échec ; il les écrit lui-même en Java.

### Correction des scopes

- **qa-socle** : déclare `slf4j-api` en `compile` (le contrat SLF4J, transmis aux consommateurs) et
  `logback-classic` en **`compile`** (le binding, transmis aux consommateurs aux runtime **et** compile).
- **Enforcer** (D6-bis) : banni les bindings concurrent (slf4j-simple, log4j-slf4j) → un seul Logback.

> **Évolution (étape 6) — de `runtime` à `compile` + garde-fou ArchUnit.** `logback-classic` était
> initialement en `runtime` pour ne **pas** exposer le binding au **compile** des consommateurs (qui ne
> doivent dépendre que de SLF4J). Mais `LogbackConfigurator` (livré par le socle, cf. plus bas) **doit
> implémenter** le type Logback `ch.qos.logback.classic.spi.Configurator` → le socle a besoin de Logback
> **au compile**, ce que `runtime` interdit. **Choix retenu : `compile`** (POM simple, 1 ligne). La règle
> « ne pas coder contre le binding » n'est plus assurée par l'**absence** de Logback au compile, mais par
> une **règle ArchUnit** (cf. **D19/α**) : *aucune classe hors `com.example.qa.log` ne dépend de
> `ch.qos.logback..`* → **échoue le build** en cas de violation. Garde-fou **plus robuste** (il attrape
> l'usage quelle que soit la façon dont Logback arrive au classpath) et **POM plus simple** que l'option
> `provided` + Parent. Application : étape 8 (avec l'implémentation du `Configurator`).

**Effet** : uniformité du moteur (tous reçoivent Logback au runtime), le `Configurator` compile, et le
couplage au binding reste **interdit côté consommateur** — non plus par scope mais par règle ArchUnit
vérifiée au build.

### Hiérarchie des responsabilités (révision)

| Responsabilité | Porté par | Avant (D16) | **Après (D16-bis, corrigé étape 6)** |
|---|---|---|---|
| Historique des steps + erreur (source FAIL_/ERROR_) | `QaLogger` (buffer ThreadLocal) | `QaLogger` | **Serenity** — `TestOutcome.getTestSteps()` + `TestStep.getException()`, lus par `TestFailureManager` (plus de buffer maison) |
| Masquage secrets avant écriture | `QaLogger` (amont) | — | **Type `Secret`** (masquage implémenté, étape 7) **+ `TestFailureManager`** (masquage à la source, `toString()`) — plus de `QaLogger` |
| Écriture des fichiers (`ERROR_`, `FAIL_`, HTML) | Logback appenders | Logback appenders | **TestFailureManager en Java** (depuis le `TestOutcome` Serenity, avec masquage à la sérialisation) |
| Format / séparation ERROR_/FAIL_ | Logback config | Logback config | **TestFailureManager** (codé en Java, identique partout) |
| Log live (console/fichier pendant le run) | **Logback (config du consommateur)** | Logback | **Logback** — *default fourni par le socle* (`Configurator` ServiceLoader, cf. ci-dessous), **surchargeable** par un `logback.xml` local |
| Exécution / répertoire / parallélisme | Surefire | Surefire | **Surefire** (inchangé) |

### Bénéfices

- **Uniformité garantie** : les artefacts d'échec sont identiques sur les 17 projets (générés par Java,
  pas par logback.xml qui peut diverger).
- **Zéro dépendance à la config du consommateur** : qu'il ait un logback.xml ou pas, ça n'impacte
  pas les artefacts contractuels.
- **Masquage garanti à l'implémentation** : les artefacts seront bâtis par `TestFailureManager` en
  **appliquant le masquage à la sérialisation** des `TestStep` Serenity (jamais depuis la sortie SLF4J
  brute d'un appender Logback qui verrait la sortie non masquée).
- **Contrat de sortie stable** (cf. D16 « contrat versionné ») : le format `KO__{ENV}__{Test}__{ts}/`
  + ses fichiers ne peuvent changer que si le socle le décide (breaking change), jamais par une
  divergence de config.

### Log live (console) : default imposé par le socle, surchargeable

Le *log live* (console / fichier courant pendant le run) n'est plus laissé au seul consommateur : le
socle en fournit un **default uniforme, activé par la simple présence du jar** — même philosophie que
l'activation native de `TestFailureManager` (D16).

**Mécanisme retenu — Logback `Configurator` (ServiceLoader)** :

- Le socle livre **`LogbackConfigurator`** (package **`log`** — mécanisme caché, constantes package-private, **aucun
  type public**, cf. D15 ; il n'y a **pas** de façade de log publique, `QaLogger` ayant été supprimée)
  implémentant `ch.qos.logback.classic.spi.Configurator`, déclarée dans
  `META-INF/services/ch.qos.logback.classic.spi.Configurator` (interne au jar). Elle **charge
  `logback-socle.xml`** (livré dans le jar) → la config reste en **XML lisible**, pas codée en Java.
  Il porte aussi les constantes du **namespace « qa »** et de la **clé `qa.logger.level`** (défaut
  `WARN`). Nom **sans préfixe `Qa`** : un mécanisme interne jamais importé n'en a pas besoin, et
  `LogbackConfigurator` dit exactement son rôle.
- Ordre de résolution Logback : `logback-test.xml` → `logback.xml` → **`Configurator` du socle** →
  défaut nu. Le Configurator n'agit donc **que** si le projet n'a aucun `logback.xml` local.
- **Conséquences** :
  - projet sans `logback.xml` (cas normal) → **reçoit le default du socle**, rien à écrire ;
  - le default **vit dans le jar** → **rien à supprimer côté projet** : impossible de l'annuler par
    inadvertance ;
  - un `logback.xml` local **gagne** (surcharge totale = opt-out explicite) ; le supprimer fait
    **retomber sur le default du socle**, jamais sur rien.

**Mécanisme « fragment includable » (`<include resource=...>`) explicitement ÉCARTÉ (YAGNI)** : il
n'apporterait qu'un raccourci « base + tweak » pour un projet voulant partir du default puis l'ajuster,
au prix d'un `logback.xml` local **obligatoire et fragile** (mêmes risques que l'annotation oubliée
rejetée en D16 : un fichier supprimé = config perdue silencieusement). Non retenu tant qu'aucun besoin
concret ne le justifie ; réintroductible plus tard **sans rupture**.

**À vérifier à l'implémentation (étape 6+)** : qu'aucune dépendance transitive (Serenity…) ne livre un
`logback.xml`/`logback-test.xml` masquant le Configurator. *Observation actuelle* : les bannières DEBUG
de Serenity dans le build = défaut nu actif → aucun `logback.xml` concurrent présent.

> Scope : ceci ne concerne **que le log live**. Les fichiers `KO__` restent **écrits en Java**
> (ci-dessus), indépendants de toute config Logback.

---

## D17 — Package & groupId : placeholders volontaires de la template

`qa-template` est un **squelette réutilisable**. Le base package et le `groupId` Maven
`com.example.qa` sont des **placeholders volontaires** (pas un oubli), personnalisés **à l'adoption
(au clone)**, **avant** tout gel d'API (étape 6) ou release. La personnalisation précédant toujours le
gel, le placeholder ne « fuit » jamais dans une API figée sous le namespace de l'adoptant.

### Pas de centralisation en une constante (impossible, et inutile)

Les références au package vivent à des **couches résolues à des moments différents** → aucune property
unique ne peut toutes les alimenter :

| Référence | Résolue à | Variable possible ? |
|---|---|---|
| `package` / `import` Java | compilation | ❌ littéral (= arborescence de dossiers) |
| `<groupId>` POM | modèle de build | ❌ littéral (coordonnées + `<parent>` ne prennent pas de property) |
| `META-INF/services/...` | runtime (ServiceLoader) | ❌ FQCN en texte |
| `logback` / `serenity.conf` | runtime | ✅ `${...}` |

On n'introduit **pas** de resource filtering Maven (machinerie pour un gain partiel qui ne couvre ni le
Java ni le groupId).

### Plutôt : configs runtime *package-agnostiques* par design

Le log d'action de synchro (`WebSync`/`MobileSync` via SLF4J natif) écrit sous un **namespace de log
stable** (`"qa"`, porté par `LogbackConfigurator`), **indépendant du base package** ; `logback-socle.xml`
cible `"qa"` (pas le package) et `serenity.conf` ne contient aucun FQCN package-dépendant → **ces
resources ne changent jamais à l'adoption**.

### Résidu réel à l'adoption (checklist, cf. README « Adoption »)

1. **Refactor IDE « Rename package »** `com.example.qa` → `<votre.package>` (déclarations + imports +
   dossiers + fichier `META-INF/services/...`).
2. **2 `<groupId>`** : `pom.xml` et `qa-socle/pom.xml` (`<parent>`).

= **1 action IDE + 2 lignes**. Surface large, opération triviale, zéro impact logique.

---

## D18 — Stratégie d'exceptions : hiérarchie unchecked + traduction en `cause` (roadmap étape 3)

- **Unchecked** : toutes les exceptions du socle étendent `RuntimeException` (via la racine). Le code
  de test n'est pas pollué de `throws`/`try-catch` ; cohérent avec Selenium/Serenity/JUnit. Corollaire
  **important** : les exceptions tierces ***checked*** (`IOException`/`FileNotFoundException` des I/O
  fichier, HTTP) **doivent être converties en unchecked à la frontière** — sinon l'API publique
  repartirait en `throws` checked, ce qu'on refuse.
- **Aucune clause `throws` dans les signatures** (harmonisé étape 6) : les exceptions étant unchecked,
  l'API publique **ne déclare pas** `throws <Exception>` — idiome standard (Selenium/Serenity/JUnit n'en
  déclarent pas non plus). Les exceptions susceptibles d'être levées restent **documentées via `@throws`
  en Javadoc**, jamais dans la signature. *(Correctif : les `throws SyncException` / `throws
  DataFileException` qui subsistaient sur `sync` et `data` ont été retirés pour cet alignement ; les
  imports d'exception devenus inutiles ont été supprimés.)*
- **Racine abstraite `QaToolkitException`** (package racine `com.example.qa`) : un seul `catch` attrape
  toute erreur d'origine socle (clé pour l'outillage de maintenance, D9). Abstraite, constructeurs
  `protected` (réorganisation du 2026-10-17, D15) : le consommateur l'attrape, il ne l'instancie ni ne la
  lève — toute erreur est levée par un sous-type de domaine.
- **4 sous-types par domaine** : `SyncException`, `DataFileException`, `SecretException`,
  `ReportingException`. **Pas de sous-types par *nature*** d'erreur (jamais `DataFileNotFoundException`…) :
  la nature précise voyage dans le **message + la `cause`**, pas dans le type.
- **Traduction d'exception** (pattern *exception translation*) : on **réutilise** les exceptions des
  libs (Selenium, POI, client HTTP) et on les **re-exprime** au point de sortie en exception socle, en
  **conservant l'originale en `cause`** (la stacktrace complète reste dans `FAIL_*.log`). On ne
  réimplémente rien.
- **Justifications non symétriques** — chaque sous-type gagne sa place pour ≥ 1 raison :

  | Exception | Diagnostic à produire | Cacher un tiers *swappable* | Convertit checked→unchecked |
  |---|---|---|---|
  | `SyncException` | **oui** (D3) | oui (Selenium ↔ Appium, D4) | — (Selenium déjà unchecked) |
  | `SecretException` | non | oui (CyberArk, D12) + message **sans secret** | oui (HTTP/IO) |
  | `ReportingException` | non | oui (ALM, D13) | oui (HTTP/IO) |
  | `DataFileException` | non | partiel (POI) | **oui (I/O fichier)** ← raison principale |

- **`SyncException`, cas particulier** : avec `FluentWait` (D3), Selenium lève au timeout un
  `TimeoutException` dont la **`cause` est la dernière exception ignorée**. WebSync la lit et en déduit
  le **message différencié** (« mauvaise page / page non chargée » si `NoSuchElementException` ;
  « application instable » si `ElementNotInteractableException`/`ElementClickInterceptedException`), qui
  alimente `TestFailureManager` et l'auto-fix (D9).
- **Capture d'échec** (`TestFailureManager`, package `failure`) : aucune exception publique nécessaire.
- **Écrites** : `QaToolkitException` à la racine + un sous-type par fonctionnalité, rangé dans son package
  (`sync`, `data`, `secret`, `reporting`), `final`. Tests : `ExceptionHierarchyTest` (racine) + un
  `*ExceptionTest` par sous-type, dans son package. Build vert. Constructeurs `(String)` et
  `(String, Throwable)` (le second porte la traduction) : **package-private** pour les sous-types (seul le
  socle les lève), `protected` pour la racine.

---

## D19 — Configuration & portée/thread-safety des composants (roadmap étape 4)

> Ici « cycle de vie » = **durée de vie / portée des objets** à l'exécution — **pas** la publication
> (ça, c'est D6/D6-bis). Le socle étant stable, l'étape se réduit à : où lire la config + thread-safety.

### Source de configuration — 100 % Serenity, socle agnostique du fichier

Le socle **ne crée aucune couche de config maison**. Il lit ses clés via l'API de config Serenity
(`EnvironmentSpecificConfiguration` / system properties), qui **fusionne** `serenity.conf` +
`serenity.properties` + system properties selon la précédence de Serenity → le socle est **agnostique
du fichier** (peu importe lequel le consommateur utilise).

- **Convention recommandée (non imposée)** : `serenity.properties` = clés simples / **legacy**
  (transition douce des anciens projets) ; `serenity.conf` = config **structurée / par environnement**
  (HOCON, format moderne, greenfield).
- Les clés propres au socle (`qa.failure.*`, D16) fonctionnent depuis l'un **ou** l'autre.
- Précédence exacte **vérifiée contre Serenity 4.2.22** (bytecode `PropertiesLocalPreferences`) :
  **propriétés système `-D…` / variables d'environnement > `serenity.conf` (HOCON) > `serenity.properties`
  (legacy)**. Mécanisme : la map de préférences est amorcée avec les propriétés système/env, puis
  `setUndefinedSystemPropertiesFrom(...)` ne remplit que les clés **non déjà définies** (le premier qui
  pose une clé gagne) ; dans `loadPreferences`, `serenity.conf` est chargé **avant** `serenity.properties`.
  Les blocs `environments { <name> { … } }` sont sélectionnés par la propriété **`environment`** (la même
  que celle d'où `TestFailureManager` lit `{ENV}`, D16). **Conséquence pratique** : un override par run en
  CI se fait en `-Dqa.xxx=…`, sans toucher au fichier.

### Portée par composant

| Composant | Portée | Sûreté parallèle |
|---|---|---|
| `WebSync` / `MobileSync` | **par instance**, encapsule le driver du **thread courant** | confinement (jamais de driver partagé) |
| `DataFileManager` (Excel/CSV) | **par usage** (1 par fichier/opération) | rien de partagé |
| `SecretManager` / `ReportingManager` | **singleton** (client HTTP réutilisé), **stateless par requête** | pas d'état par requête (cache de token = thread-safe si présent) |
| Log d'action (`WebSync`/`MobileSync` via SLF4J natif) | **sans état propre** (pas de façade ni buffer maison) | SLF4J/Logback thread-safe ; niveau du logger « qa » |
| `TestFailureManager` | **sans état**, lit le `TestOutcome` Serenity du thread + écrit un **dossier unique** `KO__` | chemins uniques → 2 échecs simultanés ne collisionnent pas |
| `LogbackConfigurator` | **one-time** au démarrage JVM (ServiceLoader) | init unique |

### État « par test » + règles de thread-safety

- **État « par test » délégué à Serenity** : l'historique (`TestOutcome`/`TestStep`) est géré par
  Serenity, confiné au test/thread courant ; le socle ne maintient **aucun buffer maison** ni son
  `remove()` (corrigé étape 6 — cf. D14).
- **Aucun `static` mutable partagé** (`static` ⇒ `final` + immuable / thread-safe / `ThreadLocal`).
- Immuabilité par défaut (`final`) ; **confinement du driver** (toujours celui du thread courant) ;
  **chemins d'artefacts uniques** (D8).

### Imposition des règles — option α (Surefire + Parent POM, 1 seul jar)

- Règle **ArchUnit** (« pas de champ `static` non-`final` ») à **intégrer au jar `qa-socle`** (ArchUnit en
  scope `compile`, **cohérent avec JUnit déjà en `compile`** → **un seul artefact**, pas de 2ᵉ jar).
- Règle **ArchUnit complémentaire — interdiction de coder contre le binding Logback** (cf. **D16-bis**) :
  *aucune classe hors `com.example.qa.log` ne doit dépendre de `ch.qos.logback..`* — le
  consommateur passe par **SLF4J**, jamais par Logback directement. Échoue le build en cas de violation.
  Remplace l'isolation par scope (Logback est en `compile`) par un garde-fou explicite, plus robuste.
- **NB (à spécifier étape 8) — clé d'activation par règle** : chaque règle ArchUnit doit exposer **sa
  propre clé de config** (défaut `true`), permettant à un projet de **désactiver une règle en urgence**
  sans changer de version du socle (échappatoire de débogage). Risque **assumé** car **visible** : un
  scan des clés d'un projet révèle immédiatement les règles bypassées (à remettre en ordre). Plus souple
  qu'un blocage dur. *(Noté ; non implémenté à ce stade.)*
- À appliquer aux tests du socle **et à imposer aux 17 consommateurs** via le **Parent POM** (`<build>
  <plugins>` actif, hérité) : Surefire **`dependenciesToScan`** sur `qa-socle` + system property
  **`qa.archunit.basePackage=${project.groupId}`**.
- ⚠️ Le `dependenciesToScan` est **obligatoire** : Surefire ne scanne que le module courant, la **seule
  présence du jar / d'ArchUnit ne déclenche rien**. Mais il est écrit **une fois dans le parent**, hérité
  → **zéro ligne côté projet**. Désactivation = override **visible** de la config parent.
- **β (`TestEngine` via ServiceLoader) écarté** : seul à marcher par pure présence du jar, mais SPI
  maison à écrire/maintenir + logique de périmètre embarquée → disproportionné pour un socle simple.

---

## D20 — Stratégie de test du socle (roadmap étape 5)

- **Test principal = un projet consommateur dédié.** Le socle existe pour être consommé → on le teste
  **comme un consommateur** : un projet qui exerce toutes ses fonctions contre un **site web de test
  bidon** (vrai navigateur/DOM pour `WebSync` : absences d'éléments, locators changés, timeouts → valide
  les **messages différenciés D3**, les artefacts `KO__` et le **masquage**).
- **Compléments légers** là où un navigateur est inutile :
  - clients HTTP (`CyberArkApiClient` / `AlmApiClient`) → **WireMock** (pas de serveur réel) ;
  - data (`ExcelFileReaderWriter` / `CsvFileReaderWriter`) → **fixtures** de fichiers (dont un `.xlsx`
    chiffré) ;
  - `TestFailureManager` (depuis le `TestOutcome` Serenity) → production des 3 artefacts + **masquage**
    (type `Secret`) vérifiés.
- **CI de non-régression** : **pas de dispositif isolé du socle**. Elle = **tests unitaires du socle** +
  **projet consommateur dédié**, exécutés contre **chaque nouvelle version du socle avant publication**
  (réf. D6/étape 2). Seuil de couverture : à définir si besoin (non bloquant).

---

## D21 — Gouvernance des releases : dépréciation, publication, gate (roadmap étape 2)

Complète D6/D6-bis (versioning, montée par outil) et D20 (CI de non-régression) en fixant **les trois
règles de gouvernance** d'une release du socle.

### Politique de dépréciation : retrait après **≥ 3 versions mineures**

- Un élément d'API retiré du contrat (méthode, type, format de sortie D8/D16) est d'abord marqué
  **`@Deprecated`** (+ Javadoc indiquant le remplacement) en version **mineure**, **jamais supprimé dans
  la foulée**.
- Le **retrait effectif** n'est autorisé qu'après **au moins 3 versions mineures** de coexistence
  (déprécié en `x.y` → retirable au plus tôt en `x.(y+3)`).
- **Rationale** : le socle est **conçu pour très peu bouger** ; les versions **MAJEURES seront rares**.
  Attendre un MAJOR pour nettoyer (SemVer pur) laisserait du code déprécié traîner **des années** — ou
  forcerait à publier un MAJOR à la moindre modification. Le délai de grâce en **mineures** est le bon
  compromis : il permet de nettoyer à un rythme raisonnable sans imposer un MAJOR.
- **Entorse assumée au SemVer strict** : ce retrait en mineure est l'**unique** exception, **bornée** (≥ 3
  mineures) et **annoncée** (`@Deprecated` + japicmp signale la rupture, réf. étape 10). Tout autre
  breaking change reste réservé au MAJOR.

### Publication : **mainteneur, manuel, sur CI verte**

- La release est **déclenchée manuellement par le mainteneur**, **uniquement** une fois la **CI au vert**
  (non-régression D20 passée).
- **Pas de publication automatique** sur tag/branche : le moment du release reste un **geste humain
  contrôlé** (lib socle consommée par ~17 projets → on garde la main sur le « quand »).
- Coût assumé : dépend de la disponibilité du mainteneur (acceptable vu la fréquence faible des releases).

### Gate de non-régression : **gate Maven (`deploy` après `verify`)**

- Le blocage vit dans le **build Maven**, pas dans Jenkins (D7, CI gérée par une autre équipe) : `deploy`
  n'est atteignable **que si `verify` passe** (tests + japicmp + ArchUnit).
- **Portable et reproductible** : même garantie en local et en CI, **indépendant de l'outil d'intégration**
  (la logique de gating reste dans le projet, pas externalisée dans le pipeline).

---

## D22 — Assertions : `void` (lève) + mode *soft assert* configurable (roadmap étapes 6/8)

### Forme : les `should…` lèvent, ne rendent rien

- Les assertions d'état (`shouldBeVisible`, `shouldContainText`, leurs négations…) **restent `void`** :
  contrat **« vérifie ou lève »** (standard JUnit/Hamcrest/Serenity). **Pas de retour `boolean`** : un
  verdict qu'on peut ignorer transforme l'assertion en **no-op silencieux** — anti-pattern. Le besoin
  booléen est **déjà** couvert par la famille **prédicats** (`is…` / `contains…`, qui rendent `boolean`).
- **Mécanisme** (corps étape 8) : `should…(By)` résout l'élément **en interne** via l'API Serenity
  (`WebElementFacade`/`WebElementState`), assertit, et lève une `AssertionError` en cas d'échec → le test
  tombe → `TestFailureManager` capture les artefacts `KO__`. Le consommateur ne manipule **jamais**
  l'élément (no-leak, BF-SYNC-04) ; `WebElementState` reste **caché**.

### Mode *soft assert* : agréger puis échouer (non bloquant pour le gel)

Besoin : pouvoir voir **toutes** les assertions cassées d'un test **en une passe** (les corriger d'un
coup), au lieu de tomber sur la première.

- **Point clé** : dur vs soft est un comportement du **corps**, **pas de la signature** — `should…`
  reste `void` dans les deux cas. **Aucune nouvelle méthode publique**, **aucun impact sur le gel**.
- Piloté par une **clé de config** **`qa.assertions.soft`** (nom **confirmé** — constante
  `SoftAssertions.SOFT_KEY`), **défaut `false`** (mode dur).
- En mode soft (`true`) : `should…` **n'lève pas** ; il **enregistre** l'échec (message + capture
  éventuelle) dans un collecteur **par test** (`ThreadLocal`) et **continue**. En **fin de test**,
  une **extension JUnit Jupiter** (`AfterTestExecutionCallback`) **vide le collecteur et fait échouer**
  (un listener Platform ne peut pas faire échouer un test — cf. D22-bis) : s'il y a au moins un échec soft,
  le test **échoue** avec le **récapitulatif agrégé** de **toutes** les assertions KO (+ artefacts) —
  comportement **`assertAll`** (AssertJ/JUnit). **Pas** de mode « warning + vert » (on ne masque jamais une
  vérification cassée à la CI).
- **Dans le rapport Serenity** (2026-10-18) : chaque échec soft survenu pendant une `@Step` y apparaît
  comme une **sous-étape rouge**, sans interrompre les étapes suivantes (mécanisme en D22-bis).
- **Infrastructure implémentée le 2026-07-12** (mécanisme tranché en D22-bis, extension
  `AfterTestExecutionCallback` auto-détectée) : classes `SoftAssertions` (collecteur + `check()`) et
  `SoftAssertionExtension` (rangées dans le package `sync` depuis le 2026-10-17, cf. D15), fichier
  `META-INF/services/org.junit.jupiter.api.extension.Extension`, autodetection activée dans le Parent
  POM — activation **prouvée empiriquement** (un soft-fail non drainé fait échouer le test via
  l'extension). Contrainte tenue : **zéro ligne** côté code de test (bascule par la seule clé). Reste
  le **branchement des `should…`** sur `AtomicStep.check(...)`, porté par l'implémentation SYNC
  (étape 8).

---

## D22-bis — Soft-assert : extension Jupiter (pas le listener) + validation du point de lecture (C1/C2)

**Amende D22** (et **confirme D16**). Tranché après un **spike** (2026-06-25) qui a levé deux pièges
identifiés à la revue du socle (C1 mécanisme soft-assert, C2 point de lecture du `TestOutcome`).

### Constat du spike (empirique)

Un `org.junit.platform.launcher.TestExecutionListener` (couche **plateforme**) reçoit `executionFinished`
**après** que le verdict du test est scellé (son `status` y est déjà `FAILED`/`SUCCESSFUL`). **Il ne peut
donc QUE l'observer, pas le changer** → impossible d'y « faire échouer » un test, ce que D22 envisageait à
tort pour le soft-assert.

### C1 — mécanisme du soft-assert (tranché)

Deux étages JUnit, deux rôles distincts, **aucune dépendance ajoutée** (`junit-jupiter-api` déjà en
`compile`, `junit-platform-launcher` déjà présent — vérifié par le spike) :

| Acteur | Couche / point d'entrée | Rôle | Activation |
|---|---|---|---|
| `should…` (mode soft) | corps du test | **enregistre** l'échec au lieu de lever, puis continue | clé `qa.assertions.soft` |
| Collecteur `ThreadLocal<List<AssertionError>>` (`SoftAssertions`, package-private, `sync`) | — | accumule les échecs soft du test courant | — |
| **Extension** `AfterTestExecutionCallback` (`SoftAssertionExtension`, `public final`, `sync`) | **moteur Jupiter**, juste après le corps, **avant** le scellé du verdict | **draine** le collecteur ; si non vide, **lève** l'agrégat (test KO) ; **vide** le `ThreadLocal` | `META-INF/services/org.junit.jupiter.api.extension.Extension` + `junit.jupiter.extensions.autodetection.enabled=true` (Parent POM, hérité → zéro ligne côté test) |
| `TestFailureManager` (`TestExecutionListener`) | **plateforme**, après le scellé | **observe** le test KO et **écrit** les fichiers `KO__` | déjà en place (présence du jar) |

- **Coopération** : l'extension **crée** le verdict (échec), le listener **écrit** les artefacts — chacun à
  son étage, sans recouvrement.
- **Verdict conditionnel** (point clé) : collecteur **vide** → l'extension **ne fait rien** → test **vert**.
  KO **si et seulement si** au moins une assertion soft a échoué. Jamais d'échec systématique, jamais
  d'échec masqué (cohérent avec « pas de warning + vert », D22).
- **Effet de bord** de l'auto-détection : elle enregistre **toutes** les extensions déclarées en service
  présentes au classpath, pas seulement celle du socle. Le socle maîtrisant ses dépendances, le risque est
  jugé **faible et acceptable** (seul coût du « zéro ligne »).

### C2 — point de lecture du `TestOutcome` (validé)

Confirme **D16** : dans `executionFinished`, `TestFailureManager` lit le `TestOutcome` Serenity via
`StepEventBus.getEventBus().getBaseStepListener().getCurrentTestOutcome()`. Le callback s'exécute **sur le
thread du test** → le `ThreadLocal` Serenity résout le **bon** outcome (steps + cause d'échec présents),
**en séquentiel ET en parallèle** (vérifié : 6 tests sur 4 workers `ForkJoinPool`, correspondance
test↔outcome parfaite, aucun croisement). `getCurrentTestOutcome()` est fiable (`latestTestOutcome()` en
filet) ; le fork Surefire (JVMs séparées) est encore plus sûr. → l'item « instant de lecture à confirmer »
de D16 est **clos**.

### Impacts

- **Aucune nouvelle signature publique, aucun impact sur le gel d'API** (mécanique d'étape 8).
- Implémentation en deux temps : **infrastructure livrée le 2026-07-12** (2 petites classes
  `SoftAssertions` + `SoftAssertionExtension`, aujourd'hui dans `sync` — + 1 fichier service + 1 paramètre
  Surefire dans le Parent POM) ; le **branchement des `should…`** suit avec l'implémentation SYNC.

### Mise à jour (revue externe 2026-07-07) — validation empirique ≠ contrat (C11)

Le constat C2 (callback sur le thread du test) est **empirique** (Jupiter 5.11.4) : le thread d'exécution
de `executionFinished` est un **détail d'implémentation** du moteur, pas un contrat JUnit Platform.
Conséquences actées :

- le filet `latestTestOutcome()` doit être un **chemin testé** (cas dégradé simulé), pas seulement
  documenté ;
- la validation C2 (séquentiel + parallèle) est **rejouée à chaque bump** de `junit.jupiter.version` —
  test de non-régression parallèle dédié dans le socle, versions restant épinglées par le Parent POM
  (D6-bis) donc le risque est contrôlé, jamais subi.

### Mise à jour (2026-10-17) — rangement dans `sync` et solutions existantes écartées

Dans la réorganisation par fonctionnalité (D15), `SoftAssertions` et `SoftAssertionExtension` rejoignent le
package **`sync`** : seuls les `should…` de `WebSync`/`MobileSync` alimentent le collecteur, ce qui permet
de rendre `SoftAssertions` **package-private** (le consommateur ne peut plus appeler `check()`).
`SoftAssertionExtension` reste `public final` (ServiceLoader l'impose). Si une autre fonctionnalité devait
un jour alimenter le soft-assert, le collecteur serait à rouvrir ou à déplacer.

**Solutions existantes examinées, aucune ne remplace l'implémentation** (déjà terminée, ~110 lignes,
testée et validée au navigateur) :

- **Serenity** `StepEventBus.enableSoftAsserts()` : en 4.2.22, quand cet indicateur est actif,
  `StepInterceptor` intercepte l'`AssertionError` levée dans une `@Step` et renvoie `null`. L'étape se
  termine en succès et **l'échec est perdu**. L'indicateur lève aussi le saut des étapes suivantes et la
  suspension des appels WebDriver après un échec. Il n'accumule rien et ne remplace donc pas le collecteur
  du socle.
- **AssertJ** (`SoftAssertions` + extension) : nécessite `@ExtendWith` et une instance injectée dans
  **chaque test** (contredit le « zéro ligne côté test »), n'offre pas de bascule hard/soft par
  configuration, et l'instance n'est pas accessible depuis un PageObject. N'est pas une dépendance du socle.
- **JUnit** `assertAll(…)` : regroupement explicite dans le test lui-même, même objection.

### Mise à jour (2026-10-18) — échecs soft visibles dans le rapport Serenity

**Problème** : en mode soft, un `should…` en échec était seulement collecté. La `@Step` qui le contenait
restait verte, et Serenity imputait l'agrégat de fin de test à la **dernière étape**, même réussie
(`SerenityTestExecutionListener` marque la dernière feuille quand JUnit est en échec et qu'aucune étape
n'est rouge). Le rapport ne montrait pas quelles vérifications avaient échoué.

**Décisions** :

- **Sous-étape de vérification** : pendant une `@Step`, chaque échec soft est rapporté comme une
  sous-étape en échec. D23 donne à chaque contrôle un intitulé stable et conserve le message
  détaillé dans le diagnostic. L'étape du test devient rouge par sa sous-étape, avec message et
  capture. Le temps du signalement, le mode soft du bus est activé (sinon seul le premier échec du test
  reçoit message et capture) ; le drapeau « une étape a échoué » est ensuite rétabli à sa valeur
  antérieure (levé, il ferait sauter les étapes suivantes et suspendrait WebDriver). Hors étape :
  collecte seule.
- **Échec rattaché au test** : avant de lever l'agrégat, `SoftAssertionExtension` marque le
  `TestOutcome` en échec ; aucune étape n'est plus imputée à tort.
- **Doublon accepté** : Serenity agrège les échecs des étapes et y ajoute l'agrégat du socle comme un
  échec de plus (comparaison par identité). Le message Serenity liste donc les échecs puis une entrée
  récapitulative ; le message JUnit (Surefire, CI) reste l'agrégat complet, l'extension passant avant
  `SerenityJUnit5Extension`, dont la relance s'ajoute en `suppressed`. Raccourcir l'agrégat est écarté :
  l'entrée en trop demeurerait et le message JUnit perdrait le détail.
- **Un dump HTML par vérification en échec** (cf. D8).

**Options écartées** :

- **`stepFailed` sur l'étape en cours** : il clôt l'étape, puis la fin normale de la méthode en clôt une
  seconde → arbre des étapes corrompu ; le second échec perd son message.
- **Marquage direct de l'étape courante** (`TestOutcome.currentStep().failedWith(…)`) : échec imputé à la
  mauvaise étape dès qu'il y a des sous-étapes ; aucun listener notifié, donc pas de capture du DOM.
- **Mode soft natif de Serenity** : avale les échecs (ci-dessus).
- **Étape de premier niveau pour un échec hors étape** : ajouterait au rapport des étapes que l'auteur du
  test n'a pas écrites.

Ces choix reposent sur des comportements internes de Serenity 4.2.22 (PA-15).

<a id="d23"></a>
## D23 — Domaine commun et rapport Serenity à deux niveaux (2026-12-15)

Le domaine générique `com.example` est commun aux deux projets. Le socle conserve
`com.example.qa`. Le projet de validation adopte `com.example.validation` pour le package et le
`groupId` Maven. Ces packages frères gardent le consommateur dans le périmètre des contrôles de
façade ArchUnit. Lors du renommage à l’adoption (D17), conserver un domaine commun et mettre
à jour les filtres Surefire et les identifiants de tests externes qui utilisent le nom qualifié.

1. La classe de test déclare ses variables locales et les passe explicitement à ses Steps.
2. Chaque méthode `@Step` d’une classe injectée par `@Steps` décrit une partie du parcours métier.
3. Les PageObjects portent les sélecteurs et les opérations sur l’écran. Ils utilisent la façade.
4. Pendant une étape, `AtomicStep` ouvre et termine une sous-étape Serenity pour chaque interaction
   de `WebSync` ou `MobileSync`. L’intitulé indique le geste et la cible si disponible. Garder les
   sélecteurs exempts de données sensibles. Les arguments de saisie restent hors du titre.

Les appels imbriqués du socle, par exemple les sondages d’une attente, restent internes au geste.
Une assertion souple en échec conserve son diagnostic et sa capture (D22-bis). Les appels directs
au pilote et les actions hors étape ne créent aucune sous-étape automatique. La politique de capture
de Serenity s’applique aussi aux sous-étapes, avec un coût en temps et en stockage.

La validation de référence est `FormReportTest` dans `qa-test`. T18 vérifie le rattachement de
l’erreur au clic sur la cible absente et T82 la poursuite après échecs souples.

### Précision D23 — Localisation de la synchronisation Web (2026-12-15)

Le test garde le déroulé fonctionnel et ses données locales. La classe de Steps orchestre les
actions et vérifie les résultats métier. Seule la page dérivée de `QaPageObject` utilise `web`
et choisit les profils et les limites de recherche. Une méthode de page rend un résultat utile
au scénario, sans transmettre `WebSync` au code appelant. Aucun héritage supplémentaire pour les
tests ou les Steps. La synchronisation, les reprises et les diagnostics restent dans le socle.

Conserver `AtomicStep` dans `sync`. Les titres, les retours typés et les assertions souples ont
été éprouvés avec Serenity 4.2.22. Les consommateurs connaissent les annotations Serenity et
l’héritage des pages. L’accès aux événements de bas niveau reste dans le socle, notamment pour
les étapes atomiques, les captures et le traitement des échecs. Lors d’une montée de version,
comparer le JAR à la référence et rejouer les parcours positifs et négatifs avec les rapports,
sur les navigateurs et le Grid ciblés. La couverture seule ne détecte ni une capture manquante
ni un changement de propagation des exceptions. Compléter par un projet pilote si les versions
transitives, les extensions ou la configuration diffèrent de celles de `qa-test`.
