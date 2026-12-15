package com.example.qa.data;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import org.apache.poi.poifs.crypt.EncryptionInfo;
import org.apache.poi.poifs.crypt.EncryptionMode;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.nio.file.Path;
import java.util.List;

/**
 * Lecture/écriture de jeux de données au format <b>Excel</b> (Apache POI), y compris classeurs
 * <b>chiffrés</b> (.xlsx protégés par mot de passe). Implémentation interne (D15) : le consommateur
 * passe par la factory {@code DataFiles}, jamais par {@code new} direct.
 *
 * <p>Ne porte que le brut Excel (lecture/écriture des cellules, feuilles, déchiffrement) ; tout le
 * commun (mapping, en-têtes, validation) vient de {@link AbstractDataFileManager}.
 *
 */
final class ExcelFileReaderWriter extends AbstractDataFileManager {

	private final String password;

	ExcelFileReaderWriter(Path file) {
		this(file, null);
	}

	ExcelFileReaderWriter(Path file, String password) {
		super(file);
		this.password = password;
	}

	private Workbook open() throws IOException {
		try (var input = Files.newInputStream(file)) {
			return WorkbookFactory.create(input, password);
		}
	}

	@Override
	protected List<List<String>> readRawRows(String source) {
		List<List<String>> rows = readSheet(source);
		validateTable(rows);
		return rows;
	}

	private List<List<String>> readSheet(String source) {
		try (var book = open()) {
			var sheet = source == null ? book.getSheetAt(0) : book.getSheet(source);
			if (sheet == null) throw new IOException("Feuille inconnue : " + source);
			var formatter = new DataFormatter();
			formatter.setUseCachedValuesForFormulaCells(true);
			List<List<String>> rows = new ArrayList<>();
			for (int i = 0; i <= sheet.getLastRowNum(); i++) {
				var row = sheet.getRow(i);
				List<String> values = new ArrayList<>();
				if (row != null) {
					for (int j = 0; j < row.getLastCellNum(); j++) {
						values.add(formatter.formatCellValue(row.getCell(j)));
					}
				}
				rows.add(values);
			}
			return rows;
		} catch (Exception e) {
			throw new DataFileException("Lecture Excel impossible : " + file + " (feuille " + source + ")", e);
		}
	}

	@Override
	protected void writeRawRows(String source, List<List<String>> rows) {
		try (Workbook book = Files.notExists(file) ? new XSSFWorkbook() : open()) {
			var sheet = source != null ? book.getSheet(source)
					: book.getNumberOfSheets() == 0 ? null : book.getSheetAt(0);
			if (sheet == null) {
				sheet = source == null ? book.createSheet() : book.createSheet(source);
			}
			for (int i = sheet.getLastRowNum(); i >= 0; i--) {
				var row = sheet.getRow(i);
				if (row != null) sheet.removeRow(row);
			}
			for (int i = 0; i < rows.size(); i++) {
				var row = sheet.createRow(i);
				var values = rows.get(i);
				for (int j = 0; j < values.size(); j++) {
					row.createCell(j).setCellValue(values.get(j));
				}
			}
			Files.write(file, serialize(book));
		} catch (Exception e) {
			throw new DataFileException("Écriture Excel impossible : " + file, e);
		}
	}

	@Override
	protected void writeCell(int row, int column, String value) {
		// Conserver les autres cellules (types, formules et styles) et les autres feuilles.
		try (var book = open()) {
			var sheet = book.getSheetAt(0);
			var target = sheet.getRow(row);
			if (target == null) target = sheet.createRow(row);
			var cell = target.getCell(column, org.apache.poi.ss.usermodel.Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
			cell.setBlank();
			cell.setCellValue(value);
			Files.write(file, serialize(book));
		} catch (Exception e) {
			throw new DataFileException("Écriture Excel impossible : " + file, e);
		}
	}

	private byte[] serialize(Workbook book) throws IOException, java.security.GeneralSecurityException {
		var bytes = new ByteArrayOutputStream();
		if (password == null) {
			book.write(bytes);
		} else {
			try (var fs = new POIFSFileSystem()) {
				var encryptor = new EncryptionInfo(EncryptionMode.agile).getEncryptor();
				encryptor.confirmPassword(password);
				try (var out = encryptor.getDataStream(fs)) {
					book.write(out);
				}
				fs.writeFilesystem(bytes);
			}
		}
		return bytes.toByteArray();
	}
}
