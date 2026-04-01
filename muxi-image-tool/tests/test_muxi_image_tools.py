import unittest
from unittest.mock import Mock, patch

from dify_plugin.errors.tool import ToolProviderCredentialValidationError

from tools.muxi_image_provider import MuxiImageToolProvider
from tools.submit_text_to_image_task import SubmitTextToImageTaskTool


class MuxiImageToolTests(unittest.TestCase):
    def test_sync_success_returns_top_level_image_url(self):
        tool = SubmitTextToImageTaskTool.from_credentials({"api_key": "test-key"})

        sync_response = Mock()
        sync_response.status_code = 200
        sync_response.json.return_value = {
            "created": 1,
            "data": [{"url": "https://img.example.com/sync.png"}],
        }

        with patch("tools.submit_text_to_image_task.requests.post", return_value=sync_response):
            message = next(tool.invoke({"model": "FLUX.1-dev", "prompt": "test"}))

        result = message.message.json_object
        self.assertEqual(result["image_url"], "https://img.example.com/sync.png")
        self.assertEqual(result["image_b64"], "")

    def test_sync_b64_success_returns_images_b64(self):
        tool = SubmitTextToImageTaskTool.from_credentials({"api_key": "test-key"})

        sync_response = Mock()
        sync_response.status_code = 200
        sync_response.json.return_value = {
            "created": 1,
            "data": [{"b64_json": "ZmFrZV9iNjQ="}],
        }

        with patch("tools.submit_text_to_image_task.requests.post", return_value=sync_response):
            message = next(tool.invoke({"model": "FLUX.1-dev", "prompt": "test", "response_format": "b64_json"}))

        result = message.message.json_object
        self.assertEqual(result["image_url"], "")
        self.assertEqual(result["image_b64"], "ZmFrZV9iNjQ=")

    def test_submit_returns_failure_when_submit_http_error(self):
        tool = SubmitTextToImageTaskTool.from_credentials({"api_key": "test-key"})

        submit_response = Mock()
        submit_response.status_code = 401
        submit_response.json.return_value = {"message": "unauthorized"}

        with patch("tools.submit_text_to_image_task.requests.post", return_value=submit_response):
            message = next(tool.invoke({"model": "FLUX.1-dev", "prompt": "test"}))

        result = message.message.json_object
        self.assertEqual(result["image_url"], "")
        self.assertIn("unauthorized", result["error_message"])

    def test_submit_requires_prompt(self):
        tool = SubmitTextToImageTaskTool.from_credentials({"api_key": "test-key"})
        message = next(tool.invoke({"model": "FLUX.1-dev"}))
        result = message.message.json_object
        self.assertIn("prompt is required", result["error_message"])

    def test_provider_validate_credentials_failed(self):
        provider = MuxiImageToolProvider()
        mock_response = Mock()
        mock_response.status_code = 401
        mock_response.json.return_value = {"message": "invalid token"}

        with patch("tools.muxi_image_provider.requests.get", return_value=mock_response):
            with self.assertRaises(ToolProviderCredentialValidationError):
                provider.validate_credentials({"api_key": "bad-key"})


if __name__ == "__main__":
    unittest.main()
