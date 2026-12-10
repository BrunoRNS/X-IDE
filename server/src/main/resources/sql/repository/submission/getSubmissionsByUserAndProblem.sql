SELECT
    c.id_user AS user_id,
    s.id_problem AS problem_id,
    s.state AS submission_state,
    s.date AS submission_date
FROM submissions s
JOIN code c ON c.id = s.code_id
WHERE c.id_user = ? AND s.id_problem = ?
ORDER BY s.date DESC
