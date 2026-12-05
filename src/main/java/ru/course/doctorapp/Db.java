package ru.course.doctorapp;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Одно соединение с SQLite и маленький набор методов вместо Spring JDBC.
 * Все операции synchronized: SQLite не любит параллельную запись.
 *
 * <p>Класс заменяет JdbcTemplate и HikariCP. Для учебного проекта одного
 * соединения достаточно: запросы выполняются последовательно.</p>
 */
public final class Db implements AutoCloseable {

    /** Превращает текущую строку ResultSet в DTO или внутреннюю запись. */
    @FunctionalInterface
    public interface RowMapper<T> {
        T map(ResultSet resultSet) throws SQLException;
    }

    /** Работа, которую нужно выполнить внутри транзакции. */
    @FunctionalInterface
    public interface Work<T> {
        T run() throws Exception;
    }

    private final Connection connection;

    /**
     * Открывает файл SQLite, включает внешние ключи и создаёт схему.
     * Если базы нет, SQLite создаст её сама.
     */
    public Db(String path) {
        try {
            Path file = Path.of(path).toAbsolutePath();
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            connection = DriverManager.getConnection("jdbc:sqlite:" + file);
            connection.setAutoCommit(true);
            exec("PRAGMA foreign_keys = ON");
            createSchema();
        } catch (Exception exception) {
            throw new IllegalStateException("Не удалось открыть базу " + path, exception);
        }
    }

    /**
     * SELECT с параметрами. Возвращает список строк, преобразованных RowMapper.
     * PreparedStatement защищает от SQL-инъекций.
     */
    public synchronized <T> List<T> query(String sql, RowMapper<T> mapper, Object... parameters) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<T> rows = new ArrayList<>();
                while (resultSet.next()) {
                    rows.add(mapper.map(resultSet));
                }
                return rows;
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка SQL: " + sql, exception);
        }
    }

    /** То же, что query, но для запроса, который должен вернуть 0 или 1 строку. */
    public synchronized <T> T queryOne(String sql, RowMapper<T> mapper, Object... parameters) {
        List<T> rows = query(sql, mapper, parameters);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** INSERT/UPDATE/DELETE. Возвращает количество изменённых строк. */
    public synchronized int update(String sql, Object... parameters) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            return statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка SQL: " + sql, exception);
        }
    }

    /**
     * INSERT, который возвращает сгенерированный id.
     * Сначала пробуем getGeneratedKeys, затем last_insert_rowid().
     */
    public synchronized long insert(String sql, Object... parameters) {
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(statement, parameters);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
            try (Statement last = connection.createStatement();
                 ResultSet row = last.executeQuery("SELECT last_insert_rowid()")) {
                if (row.next()) {
                    return row.getLong(1);
                }
            }
            throw new IllegalStateException("Не удалось получить id вставленной строки");
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка SQL: " + sql, exception);
        }
    }

    /**
     * Транзакция «всё или ничего»: commit при успехе, rollback при ошибке.
     * Заменяет Spring @Transactional.
     */
    public synchronized <T> T transaction(Work<T> work) {
        try {
            connection.setAutoCommit(false);
            T result = work.run();
            connection.commit();
            return result;
        } catch (RuntimeException exception) {
            rollbackQuietly();
            throw exception;
        } catch (Exception exception) {
            rollbackQuietly();
            throw new IllegalStateException("Ошибка транзакции", exception);
        } finally {
            try {
                connection.setAutoCommit(true);
            } catch (SQLException ignored) {
                // Соединение всё равно будет закрыто при остановке приложения.
            }
        }
    }

    public synchronized long count(String sql, Object... parameters) {
        Long value = queryOne(sql, resultSet -> resultSet.getLong(1), parameters);
        return value == null ? 0 : value;
    }

    public synchronized double average(String sql, Object... parameters) {
        Double value = queryOne(sql, resultSet -> resultSet.getDouble(1), parameters);
        return value == null ? 0 : value;
    }

    public synchronized void exec(String sql) {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка SQL: " + sql, exception);
        }
    }

    /**
     * Читает schema.sql из classpath и выполняет его по одному statement.
     * Комментарии и пустые строки пропускаются.
     */
    private void createSchema() throws IOException, SQLException {
        String schema;
        try (InputStream stream = Db.class.getResourceAsStream("/schema.sql")) {
            if (stream == null) {
                throw new IllegalStateException("schema.sql не найден в classpath");
            }
            schema = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }

        StringBuilder clean = new StringBuilder();
        for (String line : schema.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("--")) {
                clean.append(line).append('\n');
            }
        }
        for (String statementText : clean.toString().split(";")) {
            String sql = statementText.trim();
            if (!sql.isEmpty()) {
                exec(sql);
            }
        }
    }

    /** Подставляет параметры в PreparedStatement по порядку, начиная с 1. */
    private void bind(PreparedStatement statement, Object... parameters) throws SQLException {
        for (int index = 0; index < parameters.length; index += 1) {
            statement.setObject(index + 1, parameters[index]);
        }
    }

    private void rollbackQuietly() {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // Исходная ошибка важнее ошибки отката.
        }
    }

    @Override
    public synchronized void close() {
        try {
            connection.close();
        } catch (SQLException ignored) {
            // При остановке приложения это уже не критично.
        }
    }
}
