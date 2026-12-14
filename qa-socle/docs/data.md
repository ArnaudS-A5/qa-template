# Jeux de données

Pour alimenter un `@MethodSource`, retourner `DataFiles.csv(path, ';').readRows().stream()`.
Chaque ligne est une `Map<String, String>`. La première ligne contient des noms uniques non vides.
Les cellules absentes valent `""`. Le CSV utilise UTF-8 et la virgule par défaut.

```java
DataFileManager entree = DataFiles.csv(modele, ';');
DataFileManager sortie = DataFiles.excel(destination, motDePasse);
var lignes = DataFiles.generateRows(entree.readRows().get(0), 3, LocalDate.now());
sortie.writeRows("Contrats", lignes);
```

La génération est explicite. Elle place ID en tête, commence à 1 ou à l'ID numérique du modèle,
puis ajoute 1 par ligne. Les valeurs entières telles que `j+0`, `m+1` et `a-34`
deviennent des dates au format jj/MM/aaaa. La lecture simple préserve les valeurs littérales.

`writeRows` remplace les lignes de la feuille cible ou le fichier CSV entier.
Utiliser un fichier de sortie dédié. Les cellules Excel sont écrites en texte.
La surcharge avec mot de passe ouvre et écrit des classeurs XLSX chiffrés.
Les erreurs de format ou d'accès lèvent `DataFileException`.
