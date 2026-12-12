"""gunicorn entry point: gunicorn -w 1 --threads 4 edge.wsgi:app
(one worker so that only one store-and-forward thread runs)"""
import logging

from .app import create_app

logging.basicConfig(level=logging.INFO)
app = create_app()
