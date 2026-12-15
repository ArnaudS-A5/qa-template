# Remontée automatique des résultats

Le listener JUnit du socle reconnaît un identifiant indépendant du fournisseur.

```java
@Test
@WithTag("testId:1042")
void commandeLivree() { /* scénario */ }
```

Le format historique `@WithTag("alm.testId:1042")` reste accepté. Le premier
identifiant non vide gagne, en priorité sur la méthode puis sur sa classe.
Sans identifiant ou sans adaptateur installé, aucune publication n'a lieu.
Pour suspendre les publications sans modifier les scénarios, ajouter
`qa.reporting.enabled = false` dans `serenity.conf`.

## Intégration par les mainteneurs du socle

Le socle ne livre aucun fournisseur actif. Dans le package interne
`com.example.qa.reporting`, implémenter `ReportingManager` par une classe
publique à constructeur public sans argument, puis inscrire son nom complet
dans `META-INF/services/com.example.qa.reporting.ReportingManager`.
Un seul fournisseur doit être présent. Le listener est enregistré séparément
auprès de JUnit. Aucun import de ce package dans les scénarios.

L'adaptateur doit être sûr en parallèle, ouvrir et fermer ses sessions à chaque
appel et traduire l'identifiant logique vers son propre référentiel. Le listener
appelle `publishStart`, puis `publishEnd` même si le premier appel échoue.
Chaque invocation paramétrée produit son propre cycle. Les tests ignorés avant
démarrage ne sont pas publiés. Un abandon après démarrage est classé FAILED,
le contrat actuel ne disposant pas de statut distinct pour ce cas.
Les erreurs de publication sont journalisées sans leur contenu et ne changent
pas le verdict JUnit.

Le connecteur REST OpenText ALM et ses coordonnées
restent à développer. La classe provisoire AlmApiClient n'est pas enregistrée.

## Mapping externe sans modification des tests

Définir `qa.reporting.mappingFile = "config/mapping.csv"` dans `serenity.conf`
pour remplacer entièrement les annotations. Un chemin relatif part du répertoire
de travail de la JVM. Le CSV UTF-8 utilise la virgule, avec les en-têtes exacts
ci-dessous.

```csv
test,target
com.example.validation.CommandeTest#commandeLivree(),projet/campagne/42
"com.example.validation.CommandeTest#achat(java.lang.String,int)",projet/campagne/43
```

Utiliser le nom complet de classe et la signature Java sans espaces.
Les invocations paramétrées d’une méthode partagent la cible. L’adaptateur
interprète seul la deuxième colonne. Une méthode absente est ignorée même si elle
porte un tag. Le listener charge le fichier une fois au démarrage. Une clé en
double, un champ vide, un format invalide ou une erreur de lecture désactive la
publication pour tout le fichier, sans retour aux tags.
