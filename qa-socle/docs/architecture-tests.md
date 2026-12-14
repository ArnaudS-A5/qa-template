# Vérifier l’usage de la façade

Le parent Maven fait découvrir `QaArchitectureTest` à Surefire dans le jar du socle.
Il analyse les classes compilées sous le `groupId` du consommateur. Si les packages
ont une autre racine, préciser `<qa.archunit.basePackage>org.monprojet</qa.archunit.basePackage>`
dans les propriétés Maven. Une racine vide ou sans classe échoue.

Pour une validation CI indépendante de la campagne navigateur, exécuter dans le consommateur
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
| `qa.archunit.pageObjects` | Utiliser `web` pour les interactions. Les appels directs à `$`, `find` et `element` de Serenity PageObject contournent les attentes du socle. |
| `qa.archunit.facade` | Ne pas dépendre directement des listeners, de l’extension soft-assert, des classes de journalisation et des contrôles du socle. |

Pour diagnostiquer un blocage, `-Dqa.archunit.logging=false` suspend uniquement la
règle de journalisation et émet un avertissement. Retirer la surcharge après diagnostic.
Ces règles vérifient les dépendances du bytecode. La visibilité Java reste la première
protection des implémentations internes.
