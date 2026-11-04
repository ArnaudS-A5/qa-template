# Gestion de plusieurs fenêtres — avis préalable

> **Statut** : avis rédigé le 2026-10-18 pour préparer le chantier. **Rien n'est décidé** : ni le
> mécanisme, ni les noms, ni l'emplacement dans l'API. Les questions ouvertes (dernière section) sont à
> trancher à l'ouverture du sujet.

## Le besoin

Certaines applications ouvrent **jusqu'à 3 ou 4 fenêtres en chaîne** : la fenêtre principale ouvre une
fenêtre fille, qui ouvre à son tour une autre fenêtre. Le test doit interagir avec chacune, dans un ordre
ou dans l'autre. Il lui faut :

1. **savoir à tout moment** quelle fenêtre reçoit ses commandes — sinon il cherche un élément dans la
   mauvaise fenêtre et échoue sur un faux `[ABSENT]` ;
2. **passer de façon fiable** sur une fenêtre qui vient de s'ouvrir ;
3. **fermer exactement la fenêtre voulue**, puis revenir sur la bonne — sinon le test s'arrête en cours
   de route, avec une partie de son jeu de données déjà consommée.

*Hypothèse à confirmer* : les fenêtres sont ouvertes par une action dans l'application (un clic), pas
directement par le test.

## Ce que fait WebDriver

- Les commandes partent vers la fenêtre choisie par `driver.switchTo().window(handle)`, **pas** vers
  celle qui a le focus du système d'exploitation. Un `window.focus()` (cf. `setWindowFocus(By)`) ne change
  pas cette cible. La certitude d'agir dans la bonne fenêtre passe donc par un `switchTo` suivi d'une
  vérification.
- Chaque fenêtre (ou onglet) est identifiée par un **handle**, une chaîne opaque. `getWindowHandles()`
  renvoie un ensemble dont **l'ordre n'est pas garanti**.
- `driver.close()` ferme la fenêtre courante mais **ne choisit pas** de nouvelle cible : la commande
  suivante lève `NoSuchWindowException` tant qu'on n'a pas fait de `switchTo` explicite.

## Pratiques courantes

| Pratique | Principe | Avantages | Inconvénients |
|---|---|---|---|
| **Par position** | `handles.get(1)` | Trivial | L'ordre n'étant pas garanti, avec 3 ou 4 fenêtres on tombe au hasard sur l'une d'elles. **À proscrire.** |
| **Comparaison avant / après** *(la plus répandue)* | Relever les handles, faire l'action, attendre qu'un handle nouveau apparaisse, passer dessus | Identifie sans ambiguïté la fenêtre ouverte par l'action, sans dépendre des titres | Ne sait trouver que « la nouvelle » ; ambigu si une action ouvre deux fenêtres d'un coup |
| **Par titre, URL ou élément de repère** | Passer sur chaque fenêtre, garder celle qui correspond | Lisible ; retrouve une fenêtre déjà ouverte | Titres parfois dupliqués ou dynamiques ; on passe sur chaque fenêtre pendant la recherche |
| **Registre des fenêtres** | Le socle retient, pour chaque fenêtre ouverte, celle qui l'a ouverte | Reflète la chaîne ; fermeture sûre ; le retour se fait toujours explicitement vers la fenêtre parente | État à garder par test, donc à concevoir pour l'exécution parallèle (pas de champ `static` partagé) ; doit gérer les fenêtres fermées par l'application elle-même |
| **Exécution dans une fenêtre** | Passer sur la fenêtre, exécuter un bloc, revenir dans un `finally` | Le retour est garanti même si le bloc échoue | Ne couvre pas une fenêtre qui se ferme pendant le bloc |

## Proposition

Combiner la **comparaison avant / après** et le **registre**, en reprenant le principe retenu pour
`setWindowFocus(By)` : chaque passage d'une fenêtre à une autre prend un **`By` de repère** de la fenêtre
attendue. Le socle attend ce repère selon le profil de l'instance, avec le diagnostic `[ABSENT]` au
timeout. On garantit ainsi, au minimum, d'être sur la bonne page, de façon homogène avec le reste du
moteur de synchronisation.

- **Ouvrir** : action, attente d'un handle nouveau, passage sur la nouvelle fenêtre, attente du repère.
- **Revenir** sur une fenêtre déjà ouverte : `switchTo` vers son handle, attente du repère.
- **Fermer** : vérifier que la fenêtre courante est bien celle attendue, la fermer, attendre que son
  handle disparaisse, revenir explicitement à la fenêtre parente et attendre son repère.
- **Fenêtre fermée par l'application** (après « Valider », par exemple) : attendre que son handle
  disparaisse, puis revenir à la fenêtre parente.
- **Attentes** : par le `poll` du socle, jamais par `WebDriverWait` ni
  `ExpectedConditions.numberOfWindowsToBe`, qui ajouteraient une seconde horloge (C8). Les échecs sont
  traduits en `SyncException` avec diagnostic, comme pour les éléments.
- **No-leak** : un handle est une chaîne, pas un `WebElement` vivant ; l'exposer ou le masquer derrière
  un nom reste à décider.

## Pistes écartées

- **`Switch.toNewWindow()` de Serenity Screenplay** (`serenity-screenplay-webdriver`) : module absent des
  dépendances de `qa-socle`. D'après son bytecode (4.2.22), il passe sur le premier handle différent de la
  fenêtre courante, sans attendre : avec trois fenêtres, il peut revenir sur la fenêtre principale.
- **Détection par événements (WebDriver BiDi, Selenium 4)** : séduisant, mais encore jeune, et son
  support varie selon les navigateurs.

## Lien avec les jeux de données

Des fenêtres fiables réduisent le risque d'un test interrompu avec un jeu de données à moitié consommé,
sans le supprimer : un test peut échouer pour une autre raison. La consommation des données relève de
`DataFileManager` (bloc E du plan de remédiation).

## Questions ouvertes

1. Les fenêtres sont-elles toujours ouvertes par une action dans l'application, et jamais directement
   par le test ?
2. L'application ferme-t-elle parfois elle-même une fenêtre fille ?
3. Une seule action peut-elle ouvrir deux fenêtres à la fois ?
4. Faut-il traiter dans la même boîte à outils les iframes (`switchTo().frame`) et les alertes
   JavaScript, qui posent le même problème de cible ?
5. Les méthodes vont-elles sur `WebSync` ou sur un type dédié ? Noms, et exposition ou non des handles.
