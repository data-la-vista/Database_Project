from locust import HttpUser
from locust.exception import StopUser
import string
from typing import Literal
import secrets
from http import HTTPStatus
from pydantic import ValidationError
from config import HOST
from models import *

USERNAME_CHARACTERS = string.ascii_letters
PASSWORD_CHARACTERS = string.ascii_letters + string.digits
PHONE_CHARACTERS = string.digits


class BaseAuthUser(HttpUser):
    abstract = True
    host = HOST
    role: Literal["CITIZEN", "OPERATOR"]
    userData: AuthResponse | None = None

    def authenticate(self, full_name: str, email: str, password: str) -> None:
        phoneNumber: str = (
            "01"
            + secrets.choice(["0", "1", "2", "5"])
            + "".join(secrets.choice(PHONE_CHARACTERS) for _ in range(8))
        )

        self.signupUser = signUpRequest(
            fullName=full_name,
            email=email.lower(),
            password=password,
            role=self.role,
            phoneNumber=phoneNumber,
        )

        already_exists = False
        signUpUrl = "/api/auth/signup"
        with self.client.post(
            signUpUrl, json=self.signupUser.model_dump(), catch_response=True
        ) as res:
            if res.status_code == HTTPStatus.CREATED:
                try:
                    data = res.json()
                    self.userData = AuthResponse.model_validate(data)
                except (ValueError, ValidationError) as exc:
                    res.failure(f"Invalid signup payload: {exc}")
                    raise StopUser("User stopped")
                self.client.headers.update(
                    {"Authorization": f"Bearer {self.userData.token}"}
                )
                res.success()
            elif res.status_code == HTTPStatus.CONFLICT:
                already_exists = True
                res.success()
            else:
                res.failure(f"Failure in signup endpoint: {res.status_code} {res.text}")
                raise StopUser("Signup failed")

        if already_exists:
            self.signin(self.signupUser.email, self.signupUser.password)

    def signin(self, email: str, password: str):
        signInUrl = "/api/auth/login"
        with self.client.post(
            signInUrl,
            json={
                "email": email,
                "password": password,
            },
            catch_response=True,
        ) as res:
            if res.status_code != HTTPStatus.OK:
                res.failure(f"Failure in signin endpoint: {res.status_code} {res.text}")
                raise StopUser("User stopped")
            try:
                data = res.json()
                self.userData = AuthResponse.model_validate(data)
            except (ValueError, ValidationError) as exc:
                res.failure(f"Invalid signin payload: {exc}")
                raise StopUser("User stopped")
            self.client.headers.update(
                {"Authorization": f"Bearer {self.userData.token}"}
            )
            res.success()
