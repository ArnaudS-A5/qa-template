package com.example.qa.data;

import java.nio.file.Path;

/**
 * Factory <b>publique</b> des gestionnaires de données : <b>seul</b> point d'accès aux implémentations
 * package-private (Excel/CSV), conformément à D15. Le consommateur obtient un
 * {@link DataFileManager} sans jamais faire {@code new} sur une impl, ni connaître son type concret.
 *
 * <p>Un jeu de données de scénario est un fichier CSV existant. Les classeurs
 * restent disponibles pour les autres usages de lecture et d’écriture.
 * <pre>{@code
 * DataFileManager data = DataFiles.csv(Path.of("src/test/resources/ProspectTest.csv"), ';');
 * String name = data.getValue(0, "nom");
 * }</pre>
 *
 * <p>Le CSV utilise UTF-8 et la virgule par défaut.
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
			throw new DataFileException("Mot de passe Excel obligatoire pour le chiffrement de " + file);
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
}
