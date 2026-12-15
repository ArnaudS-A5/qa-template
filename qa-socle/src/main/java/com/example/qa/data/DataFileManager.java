package com.example.qa.data;

import java.util.List;
import java.util.Map;

/**
 * Contrat <b>neutre</b> de lecture/écriture de fichiers tabulaires.
 *
 * <p>Le consommateur ne dépend que de cette interface : les implémentations
 * concrètes ({@code ExcelFileReaderWriter} / {@code CsvFileReaderWriter}) sont <b>package-private</b> (D15) et
 * obtenues via la factory publique {@link DataFiles}, jamais par {@code new} direct. On peut ainsi
 * lire les JDD CSV et manipuler séparément des classeurs Excel (D5).
 *
 * <p><b>Modèle de données</b> : une ligne = une {@code Map<String,String>} dont les <b>clés sont les
 * en-têtes de colonnes</b> ; un jeu = {@code List<Map<String,String>>} (l'ordre des lignes est
 * préservé). En CSV, la première lecture charge le fichier pour cette instance. Les lignes
 * remises à l’appelant sont des copies. Ouvrir une nouvelle instance pour relire un fichier modifié ailleurs.
 *
 * <p><b>Erreurs</b> : toute défaillance (fichier introuvable, colonne attendue absente, format
 * invalide, classeur chiffré illisible...) est levée en {@link DataFileException} <b>unchecked</b>
 * (D18), l'exception bas-niveau (POI, I/O) étant conservée en {@code cause}.
 *
 */
public interface DataFileManager {

	/**
	 * Lit toutes les lignes de la source par défaut (1ʳᵉ feuille pour Excel, tout le fichier pour CSV).
	 *
	 * @return les lignes, clé = en-tête de colonne ; liste vide si aucune ligne de données
	 * @throws DataFileException en cas d'échec de lecture ou d'en-têtes invalides
	 */
	List<Map<String, String>> readRows();

	/**
	 * Lit toutes les lignes d'une source nommée (nom de feuille Excel ; ignoré en CSV).
	 *
	 * @param source nom de la feuille (Excel) à lire
	 * @return les lignes, clé = en-tête de colonne
	 * @throws DataFileException en cas d'échec de lecture, de source introuvable ou d'en-têtes invalides
	 */
	List<Map<String, String>> readRows(String source);

	/**
	 * Accès ciblé à une cellule : valeur de la colonne {@code column} à la ligne d'index {@code rowIndex}
	 * (0-based, hors ligne d'en-têtes).
	 *
	 * @param rowIndex index de la ligne de données (0-based)
	 * @param column   en-tête de la colonne
	 * @return la valeur de la cellule (chaîne), jamais {@code null} (cellule vide → chaîne vide)
	 * @throws DataFileException si l'index est hors bornes ou la colonne inconnue
	 */
	String getValue(int rowIndex, String column);

	/**
	 * Enregistre la valeur d’une cellule existante de la source par défaut. Les lectures
	 * suivantes sur cette instance voient la valeur dès le retour de la méthode.
	 *
	 * @param rowIndex index de la ligne de données, à partir de zéro, hors en-têtes
	 * @param column nom exact de la colonne
	 * @param value valeur littérale (chaîne vide pour vider la cellule)
	 * @throws DataFileException en cas de valeur nulle, d’index ou d’en-tête inconnu, ou d’échec d’écriture
	 */
	void setValue(int rowIndex, String column, String value);

	/**
	 * Écrit (ou réécrit) un jeu de lignes dans la source par défaut. Les en-têtes sont déduits des clés
	 * des {@code Map} (union ordonnée). Sert à exporter des résultats.
	 *
	 * @param rows les lignes à écrire (clé = en-tête de colonne)
	 * @throws DataFileException en cas d'échec d'écriture
	 */
	void writeRows(List<Map<String, String>> rows);

	/**
	 * Écrit (ou réécrit) un jeu de lignes dans une source nommée (feuille Excel).
	 *
	 * @param source nom de la feuille (Excel) cible
	 * @param rows   les lignes à écrire (clé = en-tête de colonne)
	 * @throws DataFileException en cas d'échec d'écriture
	 */
	void writeRows(String source, List<Map<String, String>> rows);
}
