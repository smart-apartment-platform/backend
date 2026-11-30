"""Real model + PostgreSQL compatibility check using the model author's public test photo.

This does not prove camera capture, three distinct poses, or device calibration.
No resident's face/CCCD is used and the fixture verifies the public photo's SHA-256.
"""
import math
import uuid

import pytest
from fastapi.testclient import TestClient

import db
import face_routes
from face_service import FaceService


@pytest.mark.can_model
def test_mobile_enrollment_real_model_vectors_are_readable_by_existing_web_identify_api(anh_mau_chinh_chu):
    from main import app
    image = anh_mau_chinh_chu('image_T1.jpg')
    engine = FaceService()
    resident = str(uuid.uuid4())
    app.dependency_overrides[face_routes.get_engine] = lambda: engine
    try:
        with TestClient(app) as client:
            check = client.post('/api/v1/ai/face/check', data={'strict_registration': 'true'},
                                files={'image': ('sample.jpg', image, 'image/jpeg')}).json()
            assert check['ok'], check
            response = client.post('/api/v1/ai/face/enroll', data={'resident_id': resident, 'strict_registration': 'true'},
                                   files=[('images', ('sample.jpg', image, 'image/jpeg')) for _ in range(3)])
            assert response.status_code == 200, response.text
            assert response.json()['enrolled'] == 3
            with db.get_conn() as connection:
                rows = connection.execute('SELECT embedding FROM ai.face_embedding WHERE resident_id=%s', (resident,)).fetchall()
            assert len(rows) == 3
            for (vector,) in rows:
                assert len(vector) == 512
                assert math.sqrt(sum(float(v) ** 2 for v in vector)) == pytest.approx(1, abs=1e-4)
            found = client.post('/api/v1/ai/face/identify', files={'image': ('sample.jpg', image, 'image/jpeg')}).json()
            assert found['faces'][0]['resident_id'] == resident
            assert found['faces'][0]['similarity'] > 0.95
    finally:
        app.dependency_overrides.pop(face_routes.get_engine, None)
