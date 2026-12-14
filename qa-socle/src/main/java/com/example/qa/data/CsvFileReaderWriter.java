package com.example.qa.data;

import java.nio.file.Files;
import org.apache.commons.csv.CSVFormat;
import java.nio.file.Path;
import java.util.List;

/**
 * Lecture/écriture de jeux de données au format <b>CSV</b> (texte délimité, sans POI). Implémentation
 * interne (D15) : le consommateur passe par la factory {@code DataFiles}, jamais par {@code new} direct.
 *
 * <p>Ne porte que le brut CSV (parsing/sérialisation des lignes selon le séparateur) ; tout le commun
 * (mapping, en-têtes, validation) vient de {@link AbstractDataFileManager}. En CSV, la notion de
 * « source nommée » (feuille) ne s'applique pas : le paramètre {@code source} est ignoré.
 *
 */
final class CsvFileReaderWriter extends AbstractDataFileManager {

	private final Path file;
	private final CSVFormat format;

	CsvFileReaderWriter(Path file) {
		this(file, ',');
	}

	CsvFileReaderWriter(Path file, char delimiter) {
		this.file = file;
		try {
			format = CSVFormat.RFC4180.builder().setDelimiter(delimiter).build();
		} catch (IllegalArgumentException e) {
			throw new DataFileException("Séparateur CSV invalide", e);
		}
	}

	@Override
	protected List<List<String>> readRawRows(String source) {
		try (var reader = Files.newBufferedReader(file)) {
			reader.mark(1);
			if (reader.read() != 0xfeff) reader.reset();
			try (var parser = format.parse(reader)) {
				return parser.stream().map(record -> record.toList()).toList();
			}
		} catch (Exception e) {
			throw new DataFileException("Lecture CSV impossible : " + file, e);
		}
	}

	@Override
	protected void writeRawRows(String source, List<List<String>> rows) {
		try (var writer = Files.newBufferedWriter(file); var printer = format.print(writer)) {
			printer.printRecords(rows);
		} catch (Exception e) {
			throw new DataFileException("Écriture CSV impossible : " + file, e);
		}
	}
}
