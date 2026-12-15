from pydantic import Field, SecretStr
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    ai_service_port: int = Field(default=8000, ge=1, le=65535)
    gemini_api_key: SecretStr | None = None
    gemini_model: str | None = None
    embedding_model: str | None = None


settings = Settings()
