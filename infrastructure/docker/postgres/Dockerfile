FROM pgvector/pgvector:0.8.2-pg16-bookworm

# Install PostgreSQL and PostGIS together so their patch-level binaries match.
RUN apt-get update \
    && apt-get install -y --no-install-recommends postgresql-16 postgresql-client-16 postgresql-16-postgis-3 \
    && rm -rf /var/lib/apt/lists/*
