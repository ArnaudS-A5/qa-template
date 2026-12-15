# Lire et mettre à jour un jeu de données CSV

Le scénario utilise un CSV existant, généralement dans `src/test/resources`, du même nom
que la classe Java. Le socle conserve les valeurs littérales. La première ligne contient des
en-têtes uniques et non vides. L’ordre des colonnes est libre.

## Exemple de mise à jour

Dans une **copie de travail** de `ContratTest.csv`, le numéro du contrat est à renseigner.

```csv
ID;nom;prenom;num_contrat
1;Martin;Anne;
```

Déclarer le JDD une fois dans la classe de test. La vue `DataRow` expose seulement
la lecture et l’écriture par en-tête.

```java
private final DataRow jdd = DataFiles
        .csv(Path.of("ContratTest.csv"), ';')
        .currentRow();
```

Dans la méthode de test, conserver les valeurs dans des variables locales. Ici,
`contractNumber` est le numéro renvoyé par l’application à l’étape précédente.

```java
String lastName = jdd.getValue("nom");
String firstName = jdd.getValue("prenom");
jdd.setValue("num_contrat", contractNumber);
String savedNumber = jdd.getValue("num_contrat");
```

La lecture et l’écriture portent sur la même ligne. Sans contexte d’itération, le
socle reconnaît la ligne unique après les en-têtes. Si le fichier est vide ou
contient plusieurs lignes de données, l’accès par en-tête seul lève une
`DataFileException` avec le nom du fichier. Aucune ligne n’est modifiée en cas
d’ambiguïté. La colonne `ID` ne pilote pas encore les itérations Serenity.

Le séparateur par défaut est la virgule. Utiliser la surcharge explicite pour le point-virgule.

## Durée de vie et écriture

- La première lecture valide et charge le CSV UTF-8 une fois pour cet objet. Garder la même
  instance pendant le scénario. `readRows()` fournit des copies des lignes.
- `setValue` enregistre immédiatement le CSV et actualise la mémoire après succès. Une cellule
  vide vaut `""`. Pour vider une cellule, écrire `""`. Une valeur `null` est refusée.
- Une colonne inconnue interrompt la lecture ou l’écriture avec une `DataFileException`, par
  exemple « En-tête inexistant « ville » dans ContratTest.csv ». Une ligne hors limites échoue aussi.
- L’écriture CSV réécrit le tableau dans un fichier temporaire du même répertoire. Les valeurs
  des autres cellules sont conservées. Les guillemets et la fin du fichier peuvent être normalisés.
  Le remplacement est atomique si le système de fichiers le permet.
- Utiliser un seul écrivain à la fois. Deux instances distinctes n’échangent pas leurs
  modifications en mémoire. Pour reprendre la sortie d’un autre scénario, ouvrir le CSV après
  sa sauvegarde. Une instance déjà ouverte doit être recréée pour relire les changements externes.
- `writeRows` remplace la totalité du tableau. Réserver cette opération aux exports complets.

## Accès technique au tableau

`DataFileManager` conserve les méthodes indexées pour les outils manipulant un tableau
multiligne et les tests techniques. L’index physique de données commence à zéro après
l’en-tête. Les appels par en-tête seul sont également disponibles sur le gestionnaire.
La vue `currentRow()` limite les opérations visibles dans le scénario aux deux méthodes
de `DataRow`.

## Autres fichiers

Pour les besoins hors JDD, `DataFiles.excel` lit et écrit les classeurs XLSX, y compris
chiffrés. L’accès par cellule concerne la première feuille. Excel conserve sa lecture à la
demande. `writeRows(source, rows)` remplace les lignes de la feuille indiquée.
