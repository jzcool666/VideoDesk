# 在临时目录中构造环境配置，验证本地启动器怎样解析键值并选择服务配置。
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch, Mock

import local_runtime


class LocalRuntimeTest(unittest.TestCase):
    def test_external_configuration_is_data_and_is_not_copied(self):
        with tempfile.TemporaryDirectory() as directory:
            config = Path(directory) / 'private.env'
            config.write_text('# private\nAPI_KEY="literal-$(do-not-run)"\n', encoding='utf-8')
            with patch.dict(os.environ, {}, clear=True):
                local_runtime.load_environment(config)
                self.assertEqual(os.environ['API_KEY'], 'literal-$(do-not-run)')
            self.assertEqual([p.name for p in Path(directory).iterdir()], ['private.env'])

    @patch('local_runtime.subprocess.call', return_value=0)
    @patch('local_runtime.os.chdir')
    @patch('local_runtime.load_environment')
    def test_client_uses_target_directory_and_refuses_a_different_port(self, load, chdir, call):
        with patch('sys.argv', ['local_runtime.py', '--env-file', '/private/deployment.env', 'client']):
            with self.assertRaises(SystemExit) as result:
                local_runtime.main()
        self.assertEqual(result.exception.code, 0)
        load.assert_called_once_with(Path('/private/deployment.env'))
        chdir.assert_called_with(local_runtime.ROOT / 'client')
        self.assertIn('--strictPort', call.call_args.args[0])

    @patch('local_runtime.subprocess.call', return_value=0)
    @patch('local_runtime.os.chdir')
    @patch('local_runtime.load_environment')
    def test_deployment_overrides_load_after_private_configuration(self, load, chdir, call):
        with patch('sys.argv', ['local_runtime.py', '--env-file', '/private/base.env',
                                '--env-file', '/private/resources.env', 'asr']):
            with self.assertRaises(SystemExit):
                local_runtime.main()
        self.assertEqual([c.args[0] for c in load.call_args_list],
                         [Path('/private/base.env'), Path('/private/resources.env')])

    @patch('local_runtime.subprocess.call', return_value=0)
    @patch('local_runtime.subprocess.run', return_value=Mock(stdout='-fps_mode', stderr=''))
    @patch('local_runtime.os.chdir')
    @patch('local_runtime.load_environment')
    def test_backend_reuses_configured_media_tools(self, load, chdir, run, call):
        with tempfile.TemporaryDirectory() as directory:
            with patch.dict(os.environ, {'FFMPEG_DIR': directory, 'PATH': '/existing'}):
                with patch('sys.argv', ['local_runtime.py', 'backend']):
                    with self.assertRaises(SystemExit):
                        local_runtime.main()
                self.assertTrue(os.environ['PATH'].startswith(directory + os.pathsep))
                self.assertIn('videodesk-server-', call.call_args.args[0][-1])


if __name__ == '__main__':
    unittest.main()
