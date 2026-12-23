from locust import HttpUser, constant, SequentialTaskSet
from locust.exception import StopUser
import string
from pydantic import BaseModel
from typing import Literal
import secrets
from http import HTTPStatus

USERNAME_CHARACTERS = string.ascii_letters
PASSWORD_CHARACTERS = string.ascii_letters + string.digits
PHONE_CHARACTERS = string.digits
SPRINGBOOT_URL = "http://localhost:8080"


class signUpRequest(BaseModel):
    fullName: str
    email: str
    password: str
    role: Literal["CITIZEN", "OPERATOR"]
    phoneNumber: str


class UserSummary(BaseModel):
    id: int
    fullName: str
    email: str
    role: Literal["CITIZEN", "OPERATOR"]


class AuthResponse(BaseModel):
    token: str
    tokenType: str
    expiresInMs: int
    user: UserSummary


class BaseAuthUser(HttpUser):
    abstract = True
    host = SPRINGBOOT_URL
    role: Literal["CITIZEN", "OPERATOR"]
    userData: AuthResponse

    def on_start(self) -> None:
        self.signup(self.role)

    def signup(self, role: Literal["CITIZEN", "OPERATOR"]):
        fullName: str = "".join(secrets.choice(USERNAME_CHARACTERS) for _ in range(8))
        password: str = "".join(secrets.choice(PASSWORD_CHARACTERS) for _ in range(8))
        phoneNumber: str = (
            "01"
            + secrets.choice(["0", "1", "2", "5"])
            + "".join(secrets.choice(PHONE_CHARACTERS) for _ in range(8))
        )
        email = fullName.lower() + "@gmail.com"
        userRole = role

        self.signupUser = signUpRequest(
            fullName=fullName,
            email=email,
            password=password,
            role=userRole,
            phoneNumber=phoneNumber,
        )
        signUpUrl = "/api/auth/signup"
        with self.client.post(
            signUpUrl, json=self.signupUser.model_dump(), catch_response=True
        ) as res:
            if res.status_code != HTTPStatus.CREATED:
                res.failure(f"Failure in signup endpoint: {res.status_code} {res.text}")
                raise StopUser("user stoped at line 69")
            try:
                data = res.json()
                self.userData = AuthResponse.model_validate(data)
            except:
                res.failure("Failure occured in line 76 stress test")
                raise StopUser("User stopped")
            self.client.headers.update(
                {"Authorization": f"Bearer {self.userData.token}"}
            )
            res.success()

    def signin(self):
        signInUrl = "/api/auth/login"
        with self.client.post(
            signInUrl,
            json={
                "email": self.userData.user.email,
                "password": self.signupUser.password,
            },
            catch_response=True,
        ) as res:
            if res.status_code != HTTPStatus.OK:
                res.failure("Failure in signin endpoint")
                raise StopUser("User stopped")
            if not res.json():
                data = res.json()
                self.userData = AuthResponse.model_validate(data)
                self.client.headers.update(
                    {"Authorization": f"Bearer {self.userData.token}"}
                )
                res.success()
            else:
                res.failure("Failure occured in line 96 stress test")
