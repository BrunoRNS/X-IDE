import unittest
from pathlib import Path

from infra.ogro.run import AI_VOLUME, client_command, compose_environment, seed_sql, settings


class OgroSettingsTests(unittest.TestCase):
    def test_default_settings_select_all_languages(self):
        account = settings({})

        self.assertEqual("default@xide.local", account[1])
        self.assertEqual(5, account[3])
        self.assertEqual(
            ("python", "kotlin", "java", "cpp", "c", "rust", "go", "groovy", "javascript"),
            account[4],
        )

    def test_language_aliases_and_duplicates_are_normalized(self):
        self.assertEqual(("cpp", "javascript", "go"), settings({"OGRO_LANGUAGES": "C++, js, cpp, golang"})[4])

    def test_invalid_settings_are_rejected(self):
        for values in (
            {"OGRO_DURATION_MINUTES": "0"},
            {"OGRO_LANGUAGES": "brainfuck"},
            {"OGRO_USER_PASSWORD": "x" * 101},
        ):
            with self.subTest(values=values), self.assertRaises(ValueError):
                settings(values)


class OgroClientLaunchTests(unittest.TestCase):
    def test_client_uses_a_disposable_home_for_certificate_pins(self):
        home = Path("/tmp/xide-ogro/client-home")

        command = client_command("java", home, 32768)

        self.assertIn(f"-Duser.home={home}", command)
        self.assertIn("wss://localhost:32768/ws/socket", command)


class OgroProvisioningTests(unittest.TestCase):
    def test_database_seed_contains_only_the_isolated_fixture(self):
        account = settings({
            "OGRO_USER_NAME": "Student",
            "OGRO_USER_EMAIL": "student@example.test",
            "OGRO_USER_PASSWORD": "pass'word",
            "OGRO_LANGUAGES": "python,java",
        })
        sql = seed_sql(account)

        self.assertIn("pass''word", sql)
        self.assertIn("Ogro - OBI 2023", sql)
        self.assertIn("/tmp/ogro.pdf", sql)
        self.assertIn("'python', 10000", sql)
        self.assertIn("'java', 10000", sql)
        self.assertNotIn("XIDE_OGRO_TEST_ENABLED", sql)

    def test_each_invocation_gets_unique_database_and_image_names(self):
        first = compose_environment("first1234567")
        second = compose_environment("second123456")

        self.assertNotEqual(first["OGRO_DB_NAME"], second["OGRO_DB_NAME"])
        self.assertNotEqual(first["OGRO_SERVER_IMAGE"], second["OGRO_SERVER_IMAGE"])

    def test_ai_model_cache_is_isolated_from_the_default_stack(self):
        values = compose_environment("first1234567")

        self.assertEqual(AI_VOLUME, values["OGRO_AI_VOLUME"])
        self.assertTrue(AI_VOLUME.startswith("xide-ogro-"))


if __name__ == "__main__":
    unittest.main()
