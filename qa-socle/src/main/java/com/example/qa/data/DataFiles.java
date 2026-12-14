package com.example.qa.data;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Factory <b>publique</b> des gestionnaires de données : <b>seul</b> point d'accès aux implémentations
 * package-private (Excel/CSV), conformément à D15. Le consommateur obtient un
 * {@link DataFileManager} sans jamais faire {@code new} sur une impl, ni connaître son type concret.
 *
 * <p>Exemple (data-driven JUnit 5) :
 * <pre>{@code
 * DataFileManager data = DataFiles.excel(Path.of("src/test/resources/souscription.xlsx"));
 * return data.readRows("chien").stream();
 * }</pre>
 *
 * <p>Le CSV utilise UTF-8 et la virgule par défaut. Les écritures remplacent les données de la source.
 */
public final class DataFiles {

	private DataFiles() {
	}

	/**
	 * Gestionnaire pour un classeur Excel (non chiffré).
	 *
	 * @param file chemin du fichier {@code .xlsx}
	 * @return un {@link DataFileManager} adossé à Excel
	 */
	public static DataFileManager excel(Path file) {
		return new ExcelFileReaderWriter(file);
	}

	/**
	 * Gestionnaire pour un classeur Excel <b>chiffré</b> (protégé par mot de passe).
	 *
	 * @param file     chemin du fichier {@code .xlsx} chiffré
	 * @param password mot de passe d'ouverture
	 * @return un {@link DataFileManager} adossé à Excel chiffré
	 */
	public static DataFileManager excel(Path file, String password) {
		if (password == null || password.isBlank()) {
			throw new DataFileException("Mot de passe Excel obligatoire pour le chiffrement");
		}
		return new ExcelFileReaderWriter(file, password);
	}

	/**
	 * Gestionnaire pour un fichier CSV (séparateur par défaut).
	 *
	 * @param file chemin du fichier {@code .csv}
	 * @return un {@link DataFileManager} adossé à CSV
	 */
	public static DataFileManager csv(Path file) {
		return new CsvFileReaderWriter(file);
	}

	/**
	 * Gestionnaire pour un fichier CSV avec un séparateur explicite.
	 *
	 * @param file      chemin du fichier {@code .csv}
	 * @param delimiter séparateur de colonnes (ex. {@code ';'})
	 * @return un {@link DataFileManager} adossé à CSV
	 */
	public static DataFileManager csv(Path file, char delimiter) {
		return new CsvFileReaderWriter(file, delimiter);
	}
	/**
	 * Génère des lignes avant écriture CSV ou Excel, sans modifier le modèle.
	 * ID part de la valeur numérique du modèle ou de 1. Les valeurs de forme
	 * j+0, m+1 ou a-34 sont calculées depuis la date fournie et rendues en jj/MM/aaaa.
	 *
	 * @param template modèle dont les clés ordonnées déterminent les colonnes
	 * @param count nombre de lignes à produire
	 * @param reference date de référence commune
	 * @return lignes prêtes à transmettre à {@link DataFileManager#writeRows(List)}
	 * @throws DataFileException en cas de modèle, d'identifiant ou de date invalide
	 */
	public static List<Map<String, String>> generateRows(Map<String, String> template, int count,
			LocalDate reference) {
		if (template == null || reference == null || count < 0) {
			throw new DataFileException("Modèle, date ou nombre de lignes invalide");
		}
		try {
			String id = template.get("ID");
			long first = id == null || id.isBlank() ? 1 : Long.parseLong(id);
			Map<String, String> base = new LinkedHashMap<>();
			base.put("ID", "");
			template.forEach((key, value) -> base.put(key, resolve(value, reference)));
			List<Map<String, String>> rows = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				var row = new LinkedHashMap<>(base);
				row.put("ID", Long.toString(Math.addExact(first, i)));
				rows.add(row);
			}
			return rows;
		} catch (RuntimeException e) {
			throw new DataFileException("Génération impossible : vérifier les dates et l'ID", e);
		}
	}

	private static String resolve(String value, LocalDate reference) {
		if (value == null || !value.matches("[jma][+-][0-9]+")) return value;
		long offset = Long.parseLong(value.substring(1));
		LocalDate date = switch (value.charAt(0)) {
			case 'j' -> reference.plusDays(offset);
			case 'm' -> reference.plusMonths(offset);
			default -> reference.plusYears(offset);
		};
		return date.format(DateTimeFormatter.ofPattern("dd/MM/uuuu"));
	}
}
