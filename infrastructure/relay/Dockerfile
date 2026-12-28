FROM python:3.12-slim
RUN pip install --no-cache-dir pika==1.3.2 "psycopg[binary]==3.2.9"
COPY relay.py /relay.py
USER 65534
CMD ["python", "-u", "/relay.py"]
