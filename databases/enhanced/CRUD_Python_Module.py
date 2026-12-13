"""Database operations for the Grazioso Salvare dashboard."""
import os
import re
from getpass import getpass

from pymongo import MongoClient
from pymongo.errors import PyMongoError


FIELDS = ("animal_id", "name", "animal_type", "breed", "sex_upon_outcome",
          "age_upon_outcome_in_weeks", "outcome_type", "location_lat", "location_long")
PROJECTION = dict.fromkeys(FIELDS, 1)
PROJECTION["_id"] = 0
INDEX = [("animal_type", 1), ("sex_upon_outcome", 1), ("age_upon_outcome_in_weeks", 1)]
INDEX_NAME = "rescue_type_sex_age"

RESCUES = {
    "water": ("Intact Female", 26, 156,
              ("Labrador Retriever Mix", "Chesapeake Bay Retriever", "Newfoundland")),
    "mountain": ("Intact Male", 26, 156,
                 ("German Shepherd", "Alaskan Malamute", "Old English Sheepdog",
                  "Siberian Husky", "Rottweiler")),
    "disaster": ("Intact Male", 20, 300,
                 ("Doberman Pinscher", "German Shepherd", "Golden Retriever",
                  "Bloodhound", "Rottweiler")),
}


def rescue_query(kind):
    if kind == "reset":
        return {}
    if kind not in RESCUES:
        raise ValueError("Unknown rescue type.")
    sex, youngest, oldest, breeds = RESCUES[kind]
    names = "|".join(re.escape(breed) for breed in breeds)
    pattern = rf"(?:^|/)\s*(?:{names})(?:\s+Mix)?\s*(?:/|$)"
    return {"animal_type": "Dog", "sex_upon_outcome": sex,
            "age_upon_outcome_in_weeks": {"$gte": youngest, "$lte": oldest},
            "breed": {"$regex": pattern, "$options": "i"}}


class AnimalShelter:
    def __init__(self, username=None, password=None):
        self.client = MongoClient(
            host=os.environ.get("AAC_HOST", "localhost"),
            port=int(os.environ.get("AAC_PORT", 27017)),
            username=username or os.environ.get("AAC_USER") or input("MongoDB username: "),
            password=password or os.environ.get("AAC_PASSWORD") or getpass("MongoDB password: "),
            authSource=os.environ.get("AAC_AUTH_DB", "admin"),
            serverSelectionTimeoutMS=5000,
        )
        self.database = self.client["aac"]
        self.collection = self.database["animals"]

    def create(self, data):
        if not isinstance(data, dict) or not data:
            return False
        try:
            return self.collection.insert_one(data.copy()).acknowledged
        except PyMongoError:
            return False

    def read(self, query, projection=None):
        if not isinstance(query, dict):
            raise ValueError("A query must be a dictionary.")
        return list(self.collection.find(query, projection))

    def breed_report(self, kind):
        pipeline = [
            {"$match": rescue_query(kind)},
            {"$group": {"_id": {"$ifNull": ["$breed", "Unknown"]}, "count": {"$sum": 1}}},
            {"$sort": {"count": -1, "_id": 1}},
        ]
        return list(self.collection.aggregate(pipeline))
