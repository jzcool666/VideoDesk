# 用测试客户端提交音频，模拟推理以及并发进入的情况，检查本地语音服务的返回格式与容量限制。
import unittest
from concurrent.futures import ThreadPoolExecutor
from threading import Event
from fastapi.testclient import TestClient
from local_asr import create_app, MAX_BYTES


class LocalAsrTest(unittest.TestCase):
    def setUp(self):
        self.calls = []
        self.client = TestClient(create_app(self.transcribe, 'test-only', 'small'))

    def transcribe(self, audio):
        self.calls.append(audio.read())
        return '真实转录的接口契约'

    def post(self, **kwargs):
        return self.client.post('/v1/audio/transcriptions',
                                headers={'Authorization': 'Bearer test-only'},
                                files={'file': ('audio.mp3', b'audio', 'audio/mpeg')},
                                data={'model': kwargs.get('model', 'small')})

    def test_multipart_contract(self):
        response = self.post()
        self.assertEqual(200, response.status_code)
        self.assertEqual('真实转录的接口契约', response.json()['text'])
        self.assertEqual([b'audio'], self.calls)

    def test_rejects_missing_key_before_transcription(self):
        response = self.client.post('/v1/audio/transcriptions')
        self.assertEqual(401, response.status_code)
        self.assertEqual([], self.calls)

    def test_real_sentence_times_are_preserved_in_extended_response(self):
        result={'text':'中文原文','segments':[{'start':1.25,'end':3.75,'text':'中文原文'}]}
        self.client=TestClient(create_app(lambda audio:result,'test-only','small'))
        self.assertEqual(result,self.post().json())

    def test_rejects_unconfigured_model(self):
        self.assertEqual(400, self.post(model='other').status_code)
        self.assertEqual([], self.calls)

    def test_rejects_oversized_request(self):
        response = self.client.post('/v1/audio/transcriptions',
            headers={'Authorization': 'Bearer test-only', 'Content-Length': str(MAX_BYTES + 65537)})
        self.assertEqual(413, response.status_code)

    def test_worker_recovers_after_transcription_failure(self):
        attempts = []
        def fail_once(audio):
            attempts.append(1)
            if len(attempts) == 1:
                raise ValueError('internal details must not escape')
            return 'recovered'
        self.client = TestClient(create_app(fail_once, 'test-only', 'small'))
        self.assertEqual(422, self.post().status_code)
        self.assertEqual('recovered', self.post().json()['text'])

    def test_concurrent_request_is_rejected_without_starting_second_inference(self):
        entered, release = Event(), Event()
        def blocked(audio):
            entered.set()
            if not release.wait(5):
                raise TimeoutError('test worker timed out')
            return 'done'
        self.client = TestClient(create_app(blocked, 'test-only', 'small'))
        with ThreadPoolExecutor(max_workers=1) as executor:
            first = executor.submit(self.post)
            try:
                self.assertTrue(entered.wait(2))
                self.assertEqual(429, self.post().status_code)
            finally:
                release.set()
            self.assertEqual(200, first.result(timeout=5).status_code)


if __name__ == '__main__':
    unittest.main()
