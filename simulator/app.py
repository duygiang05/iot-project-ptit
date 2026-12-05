"""Local Streamlit controls for one cached VirtualCane engine."""
import streamlit as st
from virtual_cane import SCENARIOS, VirtualCane


@st.cache_resource
def engine():
    return VirtualCane()


cane = engine()
st.title("Smart Cane Connect Pro — SIMULATOR")
st.caption("Dữ liệu và vị trí tổng hợp để thử nghiệm. LTE là nhãn mô phỏng.")
left, right = st.columns(2)
if left.button("Start", disabled=cane.running):
    try:
        cane.start()
    except OSError as exc:
        st.error(f"Không kết nối broker local: {type(exc).__name__}")
if right.button("Stop", disabled=not cane.running):
    cane.stop()
scenario = st.selectbox("Scenario", list(SCENARIOS))
if st.button("Apply scenario"):
    cane.set_scenario(scenario)
st.write(f"MQTT: {'connected' if cane.connected else 'offline'}; pending: {len(cane.pending)}")
st.subheader("Sensors")
distance = st.slider("Front distance (cm)", 0, 400, int(cane.state["distance_cm"] or 0))
tilt = st.slider("Tilt (degrees)", 0, 180, int(cane.state["tilt_angle"] or 0))
if st.button("Apply sensors"):
    cane.update(distance_cm=float(distance), tilt_angle=float(tilt))
st.subheader("Local test events")
a, b = st.columns(2)
if a.button("TEST SOS"):
    st.info("Queued " + cane.event("SOS"))
if b.button("TEST CANCEL"):
    st.info("Queued " + cane.event("CANCEL"))
st.json(cane.snapshot())
st.text("\n".join(cane.log[-20:]))
