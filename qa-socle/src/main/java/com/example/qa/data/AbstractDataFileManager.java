package com.example.qa.data;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Validation commune des tableaux et accès par en-tête. Le format reste interne au socle. */
abstract sealed class AbstractDataFileManager implements DataFileManager
		permits CsvFileReaderWriter, ExcelFileReaderWriter {

	final Path file;

	AbstractDataFileManager(Path file) {
		this.file = file;
	}

	@Override
	public List<Map<String, String>> readRows() {
		return readRows(null);
	}

	@Override
	public List<Map<String, String>> readRows(String source) {
		var table = readRawRows(source);
		List<Map<String, String>> rows = new ArrayList<>();
		for (int i = 1; i < table.size(); i++) {
			var headers = table.get(0);
			var cells = table.get(i);
			Map<String, String> row = new LinkedHashMap<>();
			for (int j = 0; j < headers.size(); j++) {
				row.put(headers.get(j), j < cells.size() ? cells.get(j) : "");
			}
			rows.add(row);
		}
		return rows;
	}

	final void validateTable(List<List<String>> table) {
		if (table.isEmpty()) return;
		var headers = table.get(0);
		validateHeaders(headers);
		for (int i = 1; i < table.size(); i++) {
			if (table.get(i).size() > headers.size()) {
				throw new DataFileException("Colonnes sans en-tête à la ligne " + (i + 1) + " dans " + file);
			}
		}
	}

	private void validateHeaders(List<String> headers) {
		if (headers.isEmpty() || headers.stream().anyMatch(h -> h == null || h.isBlank())
				|| headers.stream().distinct().count() != headers.size()) {
			throw new DataFileException("En-têtes absents, vides ou en double dans " + file);
		}
	}

	private int columnIndex(List<List<String>> table, int rowIndex, String column) {
		int index = table.isEmpty() || column == null ? -1 : table.get(0).indexOf(column);
		if (index < 0) {
			throw new DataFileException("En-tête inexistant « " + column + " » dans " + file);
		}
		if (rowIndex < 0 || rowIndex >= table.size() - 1) {
			throw new DataFileException("Index hors limites " + rowIndex + " dans " + file);
		}
		return index;
	}

	@Override
	public DataRow currentRow() {
		return new DataRow(this, this::currentIndex);
	}

	private int currentIndex() {
		int count = Math.max(0, readRawRows(null).size() - 1);
		if (count == 0) throw new DataFileException("Aucune ligne de données dans " + file);
		if (count > 1) {
			throw new DataFileException("Ligne courante indéterminée dans " + file
					+ " (" + count + " lignes de données)");
		}
		return 0;
	}

	@Override
	public String getValue(int rowIndex, String column) {
		var table = readRawRows(null);
		int index = columnIndex(table, rowIndex, column);
		var row = table.get(rowIndex + 1);
		return index < row.size() ? row.get(index) : "";
	}

	@Override
	public void setValue(int rowIndex, String column, String value) {
		if (value == null) throw new DataFileException("Valeur nulle dans " + file);
		var table = readRawRows(null);
		int index = columnIndex(table, rowIndex, column);
		writeCell(rowIndex + 1, index, value);
	}

	@Override
	public void writeRows(List<Map<String, String>> rows) {
		writeRows(null, rows);
	}

	@Override
	public void writeRows(String source, List<Map<String, String>> rows) {
		if (rows == null || rows.stream().anyMatch(Objects::isNull)) {
			throw new DataFileException("Jeu de données ou ligne null dans " + file);
		}
		var keys = new LinkedHashSet<String>();
		rows.forEach(row -> keys.addAll(row.keySet()));
		List<List<String>> raw = new ArrayList<>();
		if (!rows.isEmpty()) {
			List<String> headers = new ArrayList<>(keys);
			validateHeaders(headers);
			raw.add(headers);
			for (var row : rows) {
				raw.add(headers.stream().map(h -> Objects.toString(row.get(h), "")).toList());
			}
		}
		writeRawRows(source, raw);
	}

	protected abstract List<List<String>> readRawRows(String source);

	protected abstract void writeRawRows(String source, List<List<String>> rows);

	/** Indices physiques, ligne d’en-têtes incluse. */
	protected abstract void writeCell(int row, int column, String value);
}
