# Local virtual cane

Uses Paho MQTT 2.1.0 against a broker on this computer. All events and coordinates are synthetic TEST data. No SOS is sent unless the operator presses the UI button or calls `event()` in a test.

From the project root:

```powershell
python -m pip install -r simulator/requirements.txt
python simulator/virtual_cane.py --scenario normal --duration 60
python -m streamlit run simulator/app.py --server.address 127.0.0.1
python -m unittest discover -s simulator/tests
```

The JSON pending-event journal is stored in `simulator/.state/` (gitignored). MQTT QoS1 publication does not remove an event; only a matching `STORED` application ACK does. A lost server ACK results in replay with the same event ID. The UI keeps one cached engine across reruns. Run one instance per device ID.
