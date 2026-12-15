# Vérifier l’usage de la façade

Le parent Maven fait découvrir `QaArchitectureTest` à Surefire dans le jar du socle.
Il analyse les classes compilées sous le `groupId` du consommateur. Si les packages
ont une autre racine, préciser `<qa.archunit.basePackage>org.monprojet</qa.archunit.basePackage>`
dans les propriétés Maven. Une racine vide ou sans classe échoue.

Pour une validation indépendante de la campagne navigateur, exécuter dans le consommateur
(sans profil de campagne) la commande suivante.

```sh
mvn test -Dtest=QaArchitectureTest -Dmaven.test.failure.ignore=false
```

Cette étape est indispensable si la campagne tolère les échecs pour agréger les résultats,
ou si un filtre `-Dtest` exclut le contrôle. Dans le socle, le test correspondant est
`ArchitectureRulesTest`.

| Propriété JVM | Contrôle activé par défaut |
| --- | --- |
| `qa.archunit.staticFields` | Déclarer les champs statiques `final`. Cela ne garantit pas l’immuabilité de leur contenu. |
| `qa.archunit.logging` | Passer par SLF4J hors du package de configuration du socle. |
| `qa.archunit.pageObjects` | Utiliser `web` ou `web(profil)`. Les appels directs à `$`, `find` et `element` de Serenity PageObject et les constructions de `WebSync` dans les sous-classes de `QaPageObject` sont signalés. |
| `qa.archunit.facade` | Ne pas dépendre directement des listeners, de l’extension soft-assert, des classes de journalisation et des contrôles du socle. |

Pour diagnostiquer un blocage, `-Dqa.archunit.logging=false` suspend uniquement la
règle de journalisation et émet un avertissement. Retirer la surcharge après diagnostic.
Ces règles vérifient les dépendances du bytecode. La visibilité Java reste la première
protection des implémentations internes.

### Portée du contrôle des pages

Dans une page existante, remplacer `new WebSync()` par `web` et `new WebSync(profil)` par
`web(profil)`. Une sélection telle que `web.within(SECTION)` reste valide.
Le contrôle embarqué vérifie les appels aux constructeurs dans les sous-classes de
`QaPageObject`. Il conserve les constructeurs publics utilisés pour tester la façade.

Deux règles supplémentaires sont propres à `ConsumerArchitectureTest` dans `qa-test`.

1. Les classes des packages `pages` doivent dériver de `QaPageObject`.
2. Les scénarios et les Steps métier ne peuvent dépendre directement de `WebSync`,
   de `SyncTimeout` ou de `org.openqa.selenium..`, y compris `JavascriptExecutor`.
   Les packages `pages`, `config`, `websync`, `architecture`, `support` et `demo` sont exclus
   de cette deuxième règle pour permettre les contrôles techniques du socle.

Ces deux règles locales ne sont pas livrées dans le JAR.

## Compatibilité des versions du socle

Depuis la racine de `qa-template`, fournir le chemin absolu du jar de référence,
conservé hors de `target` pour survivre au nettoyage.

```sh
./mvnw clean verify -Dqa.baselineJar=/chemin/absolu/qa-socle-reference.jar
```

Le profil `compatibilite-api` lance japicmp à la phase `verify` et bloque les ruptures
binaires ou source sur la surface publique, y compris les ponts synthétiques générés
par javac. Sans cette propriété, la comparaison est inactive. Dès la première release,
utiliser le jar publié correspondant à la référence de compatibilité.

**Essai en copie isolée avant publication.** La comparaison du jar avec lui-même
réussit. Après suppression de `getTagName(By)` dans `AbstractSyncManager` dans cette
copie, `verify` échoue avec `METHOD_REMOVED` sur `WebSync` et `MobileSync`.
Le rapport `qa-socle/target/japicmp/verifier-api.diff` identifie les deux méthodes
comme `SYNTHETIC BRIDGE`. Pour isoler le contrôle de compatibilité de la compilation
des tests appelant la méthode supprimée, cet essai a utilisé `-Dmaven.test.skip=true`.
