"""Official upstream media API providers (iNaturalist, Wikimedia Commons, GBIF)."""

from .base import MediaProvider
from .gbif import GbifProvider
from .inaturalist import INaturalistProvider
from .wikimedia import WikimediaCommonsProvider

PROVIDER_REGISTRY: dict[str, type[MediaProvider]] = {
    "inaturalist": INaturalistProvider,
    "wikimedia": WikimediaCommonsProvider,
    "gbif": GbifProvider,
}

__all__ = [
    "MediaProvider",
    "INaturalistProvider",
    "WikimediaCommonsProvider",
    "GbifProvider",
    "PROVIDER_REGISTRY",
]
