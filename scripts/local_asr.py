# 将本机语音识别封装成 Java 客户端可访问的 HTTP 服务。
# 从 create_app 看上传音频怎样转为按时间分段的识别结果。
"""Single-machine ASR adapter for the existing Java multipart client."""
from io import BytesIO
import os
import secrets
from threading import BoundedSemaphore

from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from fastapi.responses import JSONResponse

MAX_BYTES = 8 * 1024 * 1024


def create_app(transcribe, api_key: str, model_name: str):
    if not api_key:
        raise ValueError('ASR_API_KEY is required')
    app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
    slot = BoundedSemaphore(1)

    @app.middleware('http')
    async def guard(request, call_next):
        if request.url.path != '/health':
            supplied = request.headers.get('authorization', '')
            if not secrets.compare_digest(supplied, 'Bearer ' + api_key):
                return JSONResponse({'detail': 'Unauthorized'}, status_code=401)
            length = request.headers.get('content-length', '')
            if not length.isdigit() or int(length) > MAX_BYTES + 65536:
                return JSONResponse({'detail': 'Upload too large or missing length'}, status_code=413)
        return await call_next(request)

    @app.get('/health')
    def health():
        return {'status': 'UP', 'model': model_name}

    @app.post('/v1/audio/transcriptions')
    def transcription(file: UploadFile = File(...), model: str = Form(...)):
        if model != model_name:
            raise HTTPException(400, 'Unsupported model')
        # 并发请求先尝试拿到推理名额。忙时立即回应，避免大音频都在服务进程里排队占内存。
        if not slot.acquire(blocking=False):
            raise HTTPException(429, 'Local transcription worker busy')
        try:
            audio = file.file.read(MAX_BYTES + 1)
            if not audio or len(audio) > MAX_BYTES:
                raise HTTPException(413, 'Audio must be nonempty and at most 8 MiB')
            try:
                result = transcribe(BytesIO(audio))
            except Exception:
                raise HTTPException(422, 'Audio decoding or transcription failed') from None
            return result if isinstance(result, dict) else {'text': result}
        finally:
            slot.release()
            file.file.close()

    return app


def main():
    from faster_whisper import WhisperModel
    import uvicorn

    name = os.environ.get('ASR_MODEL', 'small')
    model = WhisperModel(name, device='cpu', compute_type='int8', cpu_threads=4,
                         download_root=os.environ.get('LOCAL_ASR_MODEL_DIR', '.local/models'), local_files_only=True)

    def transcribe(audio):
        segments, _ = model.transcribe(audio, beam_size=3, vad_filter=True,
                                       condition_on_previous_text=False)
        cues = [{'start': segment.start, 'end': segment.end, 'text': segment.text.strip()}
                for segment in segments if segment.text.strip()]
        return {'text': ' '.join(cue['text'] for cue in cues).strip(), 'segments': cues}

    app = create_app(transcribe, os.environ.get('ASR_API_KEY', ''), name)
    uvicorn.run(app, host='127.0.0.1', port=18080, access_log=False, workers=1)


if __name__ == '__main__':
    main()
