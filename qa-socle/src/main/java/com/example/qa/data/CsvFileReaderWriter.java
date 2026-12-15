package com.example.qa.data;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.csv.CSVFormat;

/** Une instance conserve son CSV en mémoire. Le paramètre de feuille est ignoré. */
final class CsvFileReaderWriter extends AbstractDataFileManager {

	private CSVFormat format;
	private List<List<String>> table;
	private boolean bom;

	CsvFileReaderWriter(Path file) {
		this(file, ',');
	}

	CsvFileReaderWriter(Path file, char delimiter) {
		super(file);
		try {
			format = CSVFormat.RFC4180.builder().setDelimiter(delimiter).build();
		} catch (IllegalArgumentException e) {
			throw new DataFileException("Séparateur CSV invalide pour " + file, e);
		}
	}

	@Override
	protected List<List<String>> readRawRows(String source) {
		if (table != null) return table;
		List<List<String>> parsed;
		try (var reader = Files.newBufferedReader(file)) {
			reader.mark(1);
			bom = reader.read() == 0xfeff;
			if (!bom) reader.reset();
			try (var parser = format.parse(reader)) {
				parsed = parser.stream().map(record -> record.toList()).toList();
				if (parser.getFirstEndOfLine() != null) {
					format = format.builder().setRecordSeparator(parser.getFirstEndOfLine()).build();
				}
			}
		} catch (Exception e) {
			throw new DataFileException("Lecture CSV impossible : " + file, e);
		}
		validateTable(parsed);
		table = parsed;
		return table;
	}

	@Override
	protected void writeCell(int row, int column, String value) {
		var updated = new ArrayList<>(table);
		var cells = new ArrayList<>(updated.get(row));
		while (cells.size() <= column) cells.add("");
		cells.set(column, value);
		updated.set(row, cells);
		writeRawRows(null, updated);
	}

	@Override
	protected void writeRawRows(String source, List<List<String>> rows) {
		// Publier le nouveau contenu en mémoire uniquement après le remplacement du fichier.
		try {
			Path target = Files.isSymbolicLink(file) ? file.toRealPath() : file.toAbsolutePath();
			if (Files.exists(target) && !Files.isWritable(target)) {
				throw new IOException("Fichier en lecture seule");
			}
			Path temp = Files.createTempFile(target.getParent(), ".qa-csv-", ".tmp");
			try {
				try (var writer = Files.newBufferedWriter(temp)) {
					if (bom) writer.write(0xfeff);
					try (var printer = format.print(writer)) {
						printer.printRecords(rows);
					}
				}
				if (Files.exists(target) && Files.getFileAttributeView(target, PosixFileAttributeView.class) != null) {
					Files.setPosixFilePermissions(temp, Files.getPosixFilePermissions(target));
				}
				try {
					Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
				} catch (AtomicMoveNotSupportedException unsupported) {
					Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
				}
			} finally {
				Files.deleteIfExists(temp);
			}
			table = rows;
		} catch (IOException | SecurityException e) {
			throw new DataFileException("Écriture CSV impossible : " + file, e);
		}
	}
}
