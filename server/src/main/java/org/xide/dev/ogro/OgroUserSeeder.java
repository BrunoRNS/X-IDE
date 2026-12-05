package org.xide.dev.ogro;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/**
 * Creates or refreshes the configured local-only Ogro test account.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
final class OgroUserSeeder {

	private OgroUserSeeder() {
	}

	static void seed(Connection connection, OgroTestConfig config) throws Exception {
		Long id = findId(connection, config.userEmail());
		if (id == null) {
			try (PreparedStatement statement = connection
				.prepareStatement("INSERT INTO users (name, email, password) VALUES (?, ?, ?)")) {
				statement.setString(1, config.userName());
				statement.setString(2, config.userEmail());
				statement.setString(3, config.userPassword());
				statement.executeUpdate();
			}
			return;
		}
		try (PreparedStatement statement = connection
			.prepareStatement("UPDATE users SET name = ?, password = ? WHERE id = ?")) {
			statement.setString(1, config.userName());
			statement.setString(2, config.userPassword());
			statement.setLong(3, id);
			statement.executeUpdate();
		}
	}

	private static Long findId(Connection connection, String email) throws Exception {
		try (PreparedStatement statement = connection
			.prepareStatement("SELECT id FROM users WHERE email = ? LIMIT 1")) {
			statement.setString(1, email);
			try (ResultSet results = statement.executeQuery()) {
				return results.next() ? results.getLong("id") : null;
			}
		}
	}

}
