"""Run inside the pinned Dify image; no real credentials or provider calls are used."""

import unittest
from types import SimpleNamespace
from unittest.mock import MagicMock, patch
from uuid import uuid4

from flask import Flask
import model_registry_bridge as bridge


class FakeService:
    def __init__(self):
        self.copies = {}
        self.active = None
        self.fail_after_create = False
        self.created = 0

    def get_provider_list(self, workspace):
        return [SimpleNamespace(provider="test/provider")]

    def create_provider_credential(self, workspace, provider, credentials, name):
        self.created += 1
        self.copies[name] = {"id": str(uuid4()), "values": credentials.copy()}
        if self.fail_after_create:
            self.fail_after_create = False
            raise RuntimeError("plugin error containing test-secret")

    def update_provider_credential(self, workspace, provider, credentials, credential_id, name):
        self.copies[name]["values"] = credentials.copy()

    def switch_active_provider_credential(self, workspace, provider, credential_id):
        self.active = credential_id

    def remove_provider_credential(self, workspace, provider, credential_id):
        name = next(k for k, v in self.copies.items() if v["id"] == credential_id)
        del self.copies[name]

    def create_model_credential(self, workspace, provider, model_type, model, credentials, name):
        self.create_provider_credential(workspace, provider, credentials, name)

    def update_model_credential(self, workspace, provider, model_type, model, credentials, credential_id, name):
        self.update_provider_credential(workspace, provider, credentials, credential_id, name)

    def switch_active_custom_model_credential(self, workspace, provider, model_type, model, credential_id):
        self.active = credential_id

    def add_model_credential_to_model_list(self, *args):
        raise AssertionError("An existing custom model must not be added again")


class RegistryBridgeTest(unittest.TestCase):
    def setUp(self):
        self.service = FakeService()
        self.source = uuid4()
        self.credential = uuid4()
        self.versions = {}
        self.redis = MagicMock()
        self.redis.get.side_effect = lambda key: self.versions.get(key)
        self.redis.set.side_effect = lambda key, value: self.versions.update({key: value})
        self.redis.lock.return_value.acquire.return_value = True
        self.patches = [
            patch.object(bridge, "configured_workspace", return_value="workspace"),
            patch.object(bridge, "db", MagicMock()),
            patch.object(bridge, "redis_client", self.redis),
            patch.object(bridge, "ModelProviderService", return_value=self.service),
            patch.object(bridge, "model_definitions", return_value=[]),
            patch.object(bridge, "find_copy", side_effect=lambda workspace, provider, entry:
                         self.service.copies.get(bridge.copy_name(entry.id), {}).get("id")),
            patch.object(bridge, "Session", MagicMock()),
        ]
        for item in self.patches:
            item.start()
        self.app = Flask(__name__)
        self.app.add_url_rule("/sync/<uuid:source_id>", view_func=bridge.synchronize_provider, methods=["PUT"])
        self.client = self.app.test_client()

    def tearDown(self):
        for item in reversed(self.patches):
            item.stop()

    def payload(self, revision=1, **changes):
        entry = {"id": str(self.credential), "active": True, "credentials": {"api_key": "test-secret"}}
        entry.update(changes)
        return {"provider": "test/provider", "revision": revision, "credentials": [entry]}

    def send(self, payload):
        return self.client.put(f"/sync/{self.source}", json=payload)

    def test_lost_response_retry_updates_the_same_copy_and_redacts_errors(self):
        self.service.fail_after_create = True
        first = self.send(self.payload())
        self.assertEqual(first.status_code, 502)
        self.assertNotIn(b"test-secret", first.data)
        second = self.send(self.payload())
        self.assertEqual(second.status_code, 200)
        self.assertEqual(self.service.created, 1)
        self.assertEqual(len(self.service.copies), 1)

    def test_old_revision_cannot_restore_an_old_key(self):
        self.assertEqual(self.send(self.payload(2, credentials={"api_key": "new"})).status_code, 200)
        self.assertEqual(self.send(self.payload(1)).status_code, 409)
        self.assertEqual(next(iter(self.service.copies.values()))["values"], {"api_key": "new"})

    def test_deletion_is_retryable_and_does_not_remove_unmanaged_credentials(self):
        self.service.copies["legacy"] = {"id": "legacy", "values": {}}
        self.assertEqual(self.send(self.payload()).status_code, 200)
        deleted = self.payload(2, active=False, deleted=True, credentials={})
        self.assertEqual(self.send(deleted).status_code, 200)
        self.assertEqual(self.send(deleted).status_code, 200)
        self.assertEqual(set(self.service.copies), {"legacy"})

    def test_custom_model_retry_does_not_readd_an_existing_model(self):
        payload = self.payload(model_type="text-embedding", model="test-embedding")
        self.assertEqual(self.send(payload).status_code, 200)
        self.assertEqual(self.send(payload).status_code, 200)
        self.assertEqual(self.service.created, 1)

    def test_rebuild_recreates_runtime_copy_with_same_platform_identity(self):
        payload = self.payload()
        self.assertEqual(self.send(payload).status_code, 200)
        first_name = next(iter(self.service.copies))
        self.service.copies.clear()
        self.versions.clear()
        self.assertEqual(self.send(payload).status_code, 200)
        self.assertEqual(next(iter(self.service.copies)), first_name)

    def test_duplicate_active_scopes_and_busy_lock_are_rejected(self):
        payload = self.payload()
        payload["credentials"].append(self.payload()["credentials"][0] | {"id": str(uuid4())})
        self.assertEqual(self.send(payload).status_code, 400)
        self.redis.lock.return_value.acquire.return_value = False
        self.assertEqual(self.send(self.payload()).status_code, 409)
        self.assertEqual(self.service.created, 0)


if __name__ == "__main__":
    unittest.main()
