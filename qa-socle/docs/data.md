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

La classe de test conserve le gestionnaire et affecte les valeurs à des variables locales
inspectables dans le débogueur. Dans cet exemple, `contractNumber` est le numéro renvoyé
par l’application à l’étape précédente.

```java
DataFileManager data = DataFiles.csv(Path.of("ContratTest.csv"), ';');
String lastName = data.getValue(0, "nom");
String firstName = data.getValue(0, "prenom");
data.setValue(0, "num_contrat", contractNumber);
String savedNumber = data.getValue(0, "num_contrat");
```

L’index `0` désigne la première ligne après les en-têtes. L’index est indépendant de la
valeur de la colonne `ID`. Le socle ne lance aucune itération automatique.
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

## Autres fichiers

Pour les besoins hors JDD, `DataFiles.excel` lit et écrit les classeurs XLSX, y compris
chiffrés. L’accès par cellule concerne la première feuille. Excel conserve sa lecture à la
demande. `writeRows(source, rows)` remplace les lignes de la feuille indiquée.
