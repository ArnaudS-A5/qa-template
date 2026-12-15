# QA Template --- Revue d'architecture

## Domaine Reporting / Test Management

Ce document consolide les remarques et points d'attention issus de la
revue du domaine Reporting. Les recommandations décrivent les pistes proposées
à l'époque. Le [guide de publication](docs/reporting.md) décrit le contrat actuel.

## Constat

-   Architecture globale saine.
-   Reporting automatique via listener JUnit.
-   Transparence pour les projets consommateurs.

## Abstraction incomplète

Lors de la revue, le nom du champ et le tag de sélection dépendaient
du gestionnaire de tests. Changer d'outil aurait exigé de modifier
les scénarios.

### Recommandations

-   Neutraliser complètement le contrat.
-   Confier à l’adaptateur la traduction des références métier.
-   Utiliser des identifiants métier neutres.
-   Conserver `TestExecutionReport` comme modèle extensible.

## Gestion des exécutions

`publishStart()` devrait retourner une référence d'exécution réutilisée
par `publishEnd()`.

Ne pas confondre : - Test - Exécution

## Compatibilité

Le déclencheur doit rester JUnit Platform afin de fonctionner à
l'identique : - IDE - Maven

## Authentification

Recommandation : une session par JVM.

Partager la session entre les threads d'une même JVM si le client est
thread-safe.

Ne jamais partager entre : - forks Maven - JVM -
machines

## Distinction des niveaux

-   Thread
-   Fork Maven
-   JVM
-   Node Selenium

Les nodes Selenium ne publient jamais les résultats.

## Gestion de session

-   authentification au premier appel
-   réutilisation cookies/token
-   réauthentification automatique sur expiration
-   rejeu unique
-   fermeture propre

## Résilience

Prévoir timeout, retry exponentiel, circuit breaker, journalisation et
éventuellement une file asynchrone.

## Modes

-   OFF
-   LOCAL

## Actions à réaliser

-   Neutraliser l'abstraction.
-   Retirer du contrat les noms propres au fournisseur.
-   Introduire une référence d'exécution.
-   Documenter officiellement la stratégie de session par JVM.
-   Documenter Thread / Fork / JVM / Selenium.
-   Prévoir la résilience réseau.
-   Ajouter les modes OFF / LOCAL.
