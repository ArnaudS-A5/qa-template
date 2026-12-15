# Remontée automatique des résultats

JUnit Platform charge `ReportingListener` avec le socle. Le listener transmet les
résultats à un adaptateur optionnel. Le socle ne fournit aucun adaptateur actif.
Sans adaptateur ou sans référence de cas, le test s'exécute sans publication.
Pour suspendre les publications, définir `qa.reporting.enabled = false` dans
`serenity.conf`. La valeur par défaut est `true`.

## Associer un test à un cas

Par défaut, le listener lit uniquement les tags de type `caseReference`.
Dans un test JUnit, annoter la méthode avec `net.serenitybdd.annotations.WithTag`.

```java
@Test
@WithTag("caseReference:PROSPECT-01")
void creationProspect() { /* scénario */ }
```

Le listener retient la première référence non vide de la méthode ou, à défaut,
de sa classe de déclaration. Le scénario n'importe aucun type du package
`reporting`. Seul l'adaptateur interprète la référence métier.

## Remplacer les tags par un fichier de correspondance

Définir `qa.reporting.mappingFile = "config/mapping.csv"` dans `serenity.conf`.
Le chemin relatif part du répertoire de travail de la JVM. Le listener charge
une seule fois ce CSV UTF-8, délimité par des virgules. Les deux en-têtes
doivent respecter l'ordre et la casse de cet exemple.

```csv
test,target
com.example.validation.ProspectTest#creationProspect(),PROSPECT-01
"com.example.validation.ProspectTest#recherche(java.lang.String,int)",PROSPECT-02
```

La colonne `test` contient le nom complet de la classe et la signature Java
sans espaces. Entourer de guillemets les signatures contenant une virgule.
La colonne `target` contient la référence que le listener transmet à l'adaptateur.
Les invocations paramétrées d'une méthode partagent cette référence.

En mode fichier, le listener ignore les tags, y compris si une méthode manque
dans le CSV. Si le fichier est illisible ou contient une erreur, le listener
désactive toute publication sans revenir aux tags. Il rejette les en-têtes
incorrects, les lignes invalides, les champs vides et les clés `test` en double.

## Installer un adaptateur

Dans le package interne `com.example.qa.reporting`, implémenter `ReportingManager`
par une classe publique à constructeur public sans argument. Inscrire son nom
complet dans `META-INF/services/com.example.qa.reporting.ReportingManager`.
Le listener utilise `ServiceLoader` et désactive la publication si plusieurs
adaptateurs sont présents ou si l'initialisation échoue.

Le socle déclare déjà `com.example.qa.reporting.ReportingListener` dans
`META-INF/services/org.junit.platform.launcher.TestExecutionListener`, avec
le listener de capture d'échec. Les deux fichiers de services ont des rôles
distincts.

## Cycle d'une invocation

Pour chaque invocation démarrée dont la méthode a une référence, le listener
appelle `publishStart(String caseReference)`, puis `publishEnd(TestExecutionReport)`,
même si le premier appel échoue. Le rapport contient la même référence et le
statut final. Un succès donne `PASSED`, un échec ou un abandon après démarrage
donne `FAILED`. Un test ignoré avant le démarrage ne produit aucun appel.

L'adaptateur doit supporter les appels parallèles et gérer lui-même ses
sessions et son authentification. Le listener journalise le type des erreurs
de publication sans exposer leur message et conserve le verdict JUnit.
