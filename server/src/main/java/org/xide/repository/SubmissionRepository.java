package org.xide.repository;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.xide.models.Code;
import org.xide.models.Problem;
import org.xide.models.Submission;
import org.xide.models.User;
import org.xide.models.enums.SubmissionState;
import org.xide.utils.SqlUtil;

/**
 * JDBC repository for submissions: lists problems, participants, and submissions ordered
 * by date for competition views.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public class SubmissionRepository {

	public record SubmissionSummary(Long userId, Long problemId, SubmissionState state, LocalDateTime date) {
	}

	public static long insertSubmission(Long userId, Long problemId, Path sourceFile, SubmissionState state)
			throws Exception {
		java.sql.Connection conn = Connection.connect();
		synchronized (conn) {
			boolean autoCommit = conn.getAutoCommit();
			conn.setAutoCommit(false);
			try {
				long codeId = insertCode(conn, userId, problemId, sourceFile);
				long submissionId = insertSubmissionRecord(conn, codeId, problemId, state);
				conn.commit();
				return submissionId;
			}
			catch (Exception error) {
				conn.rollback();
				throw error;
			}
			finally {
				conn.setAutoCommit(autoCommit);
			}
		}
	}

	private static long insertCode(java.sql.Connection conn, Long userId, Long problemId, Path sourceFile)
			throws Exception {
		String sql = SqlUtil.readSqlToString("sql/repository/submission/insertCode.sql");
		try (PreparedStatement statement = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
			statement.setString(1, sourceFile.toString());
			statement.setLong(2, userId);
			statement.setLong(3, problemId);
			statement.executeUpdate();
			try (ResultSet keys = statement.getGeneratedKeys()) {
				if (keys.next()) {
					return keys.getLong(1);
				}
			}
		}
		throw new IllegalStateException("The database did not return the code id.");
	}

	private static long insertSubmissionRecord(java.sql.Connection conn, long codeId, Long problemId,
			SubmissionState state) throws Exception {
		String sql = SqlUtil.readSqlToString("sql/repository/submission/insertSubmission.sql");
		try (PreparedStatement statement = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
			statement.setString(1, state.toString().toLowerCase(Locale.ROOT));
			statement.setLong(2, codeId);
			statement.setLong(3, problemId);
			statement.executeUpdate();
			try (ResultSet keys = statement.getGeneratedKeys()) {
				if (keys.next()) {
					return keys.getLong(1);
				}
			}
		}
		throw new IllegalStateException("The database did not return the submission id.");
	}

	public static List<Problem> getProblems() throws Exception {
		String sql = SqlUtil.readSqlToString("sql/repository/submission/getProblems.sql");
		java.sql.Connection conn = Connection.connect();
		try (PreparedStatement statement = conn.prepareStatement(sql); ResultSet result = statement.executeQuery()) {
			List<Problem> problems = new ArrayList<>();
			while (result.next()) {
				Problem problem = new Problem();
				problem.setId(result.getLong("id"));
				problem.setTitle(result.getString("title"));
				problem.setBalao(result.getString("balao"));
				problems.add(problem);
			}
			return problems;
		}
	}

	public static List<User> getParticipants() throws Exception {
		String sql = SqlUtil.readSqlToString("sql/repository/submission/getParticipants.sql");
		java.sql.Connection conn = Connection.connect();
		try (PreparedStatement statement = conn.prepareStatement(sql); ResultSet result = statement.executeQuery()) {
			List<User> users = new ArrayList<>();
			while (result.next()) {
				users.add(new User(result.getString("name"), null, result.getString("email"), result.getLong("id")));
			}
			return users;
		}
	}

	public static List<Submission> getSubmissionOrdemByDate() throws Exception {
		String sql = SqlUtil.readSqlToString("sql/repository/submission/getSubmissionOrderByDate.sql");

		java.sql.Connection conn = Connection.connect();
		try (PreparedStatement statement = conn.prepareStatement(sql); ResultSet result = statement.executeQuery()) {
			List<Submission> submissions = new ArrayList<>();
			while (result.next()) {
				submissions.add(getSubmission(result));
			}
			return submissions;
		}
	}

	public static List<SubmissionSummary> getSubmissionsByUserAndProblem(long userId, long problemId) throws Exception {
		String sql = SqlUtil.readSqlToString("sql/repository/submission/getSubmissionsByUserAndProblem.sql");
		java.sql.Connection conn = Connection.connect();
		try (PreparedStatement statement = conn.prepareStatement(sql)) {
			statement.setLong(1, userId);
			statement.setLong(2, problemId);
			try (ResultSet result = statement.executeQuery()) {
				List<SubmissionSummary> submissions = new ArrayList<>();
				while (result.next()) {
					String stateValue = result.getString("submission_state");
					SubmissionState state = SubmissionState.valueOf(stateValue.toUpperCase(Locale.ROOT));
					Timestamp timestamp = result.getTimestamp("submission_date");
					LocalDateTime date = timestamp == null ? null : timestamp.toLocalDateTime();
					submissions.add(new SubmissionSummary(result.getLong("user_id"), result.getLong("problem_id"),
							state, date));
				}
				return submissions;
			}
		}
	}

	private static Submission getSubmission(ResultSet result) throws SQLException {
		User user = getUser(result);
		Problem problem = getProblem(result);
		Code code = getCode(result, user, problem);

		String stateValue = result.getString("submission_state");
		SubmissionState state = SubmissionState.valueOf(stateValue.toUpperCase(Locale.ROOT));
		Submission submission = new Submission(user, code, problem, state, result.getLong("submission_id"));
		Timestamp timestamp = result.getTimestamp("submission_date");
		LocalDateTime date = timestamp == null ? null : timestamp.toLocalDateTime();
		submission.setDate(date);
		return submission;
	}

	private static User getUser(ResultSet result) throws SQLException {
		return new User(result.getString("user_name"), null, result.getString("user_email"), result.getLong("user_id"));
	}

	private static Problem getProblem(ResultSet result) throws SQLException {
		Problem problem = new Problem();
		problem.setId(result.getLong("problem_id"));
		problem.setTitle(result.getString("problem_title"));
		String pdf = result.getString("problem_pdf");
		String balao = result.getString("problem_balao");
		if (pdf != null) {
			problem.setPdf(Paths.get(pdf));
		}
		problem.setBalao(balao);
		return problem;
	}

	private static Code getCode(ResultSet result, User user, Problem problem) throws SQLException {
		String file = result.getString("code_file");
		Code code = new Code(Paths.get(file), problem, result.getLong("code_id"), user);
		code.setUser(user);
		return code;
	}

}
