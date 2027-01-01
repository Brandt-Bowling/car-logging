# Garage Journal (Car Logger)

A personal vehicle management and telemetry insights context for tracking maintenance, tire lifecycles, driving activity, and EV charging economics across a household garage.

## Language

### Maintenance & Fueling

**Service Record**:
A logged vehicle maintenance, repair, or inspection event recording the date, odometer reading, optional cost, notes, and optional receipt attachment.
_Avoid_: Record, maintenance log

**Fuel Fill-Up**:
A discrete refueling event for a gasoline-powered vehicle recording fuel volume dispensed, cost, odometer reading, and whether the tank was filled completely for tank-to-tank fuel economy tracking.
_Avoid_: Gas log, refuel, pump entry

### EV Charging & Utility Analysis

**Utility Bill**:
A periodic statement from an electric utility provider covering a specific **Billing Period**, recording total household electricity consumption (kWh), **Volumetric Charges**, and **Fixed Monthly Charges**.
_Avoid_: Electric receipt, power invoice

**Billing Period**:
The inclusive start and end date window covered by a **Utility Bill**.
_Avoid_: Statement cycle, meter window

**Fixed Monthly Charge**:
Non-volumetric utility fees billed per statement regardless of electricity consumption (such as customer charges, basic service fees, or grid connection fees).
_Avoid_: Base tax, standing fee

**Volumetric Charge**:
The portion of a **Utility Bill** that scales with electricity usage (Total Bill Amount minus Fixed Monthly Charges), including generation/supply, delivery/transmission, and per-kWh riders or taxes.
_Avoid_: Usage fee, variable bill

**Effective Rate**:
The per-kilowatt-hour cost of home electricity ($/kWh) derived from a **Utility Bill** as the Variable Blended Rate (Volumetric Charges ÷ Total Billed kWh), or a user-specified manual override.
_Avoid_: Blended rate, tariff rate, unit price

**Charging Session**:
A discrete EV charging event with a date/timestamp, energy dispensed (kWh), a charging venue (**Home Charging**, **Work Charging**, or **Public Charging**), and an optional vehicle assignment.
_Avoid_: Plug-in event, charge log, fill-up

**Charger Usage Summary**:
An aggregated record of total energy dispensed (kWh) over a multi-day date range when per-session timestamps are unavailable, prorated evenly across the days in its window.
_Avoid_: Bulk usage, monthly charger total

**Home Charging**:
Electricity dispensed at a residential charger whose cost is calculated by multiplying session kWh by the applicable **Utility Bill** **Effective Rate** (or the fallback rate when no bill covers the date).
_Avoid_: Level 2 charging, domestic charging

**Work Charging**:
Free electricity (`$0.00/kWh`) dispensed at a workplace charger, tracked for total EV energy/efficiency and estimated avoided home charging cost rather than out-of-pocket spend.
_Avoid_: Office charging, J1772 charging, employer charging

**Public Charging**:
Electricity dispensed at a commercial or DC fast charger (e.g., Supercharger, Electrify America) billed directly per session rather than through a residential **Utility Bill**.
_Avoid_: External charging, away charging

**Shared Charger Usage**:
Unassigned **Home Charging** energy (kWh) from a charger shared by multiple EVs in the garage, attributed across active EVs in proportion to their telemetry miles driven during the interval (or split equally when interval miles are zero).
_Avoid_: Unallocated kWh, fleet pool

### Comparative Insights

**Observation Window**:
The selected calendar time span (Week, Month, 3 Months, or Year, optionally offset into the past) that scopes all metrics on the Insights tab.
_Avoid_: Date filter, reporting bucket, time frame

**Gas Equivalent Cost**:
The estimated fuel cost if the telemetry miles driven by an EV during an **Observation Window** had instead been driven in a baseline gasoline or hybrid vehicle (Miles ÷ Effective Baseline MPG × Gas Price). When **Winter MPG Degradation** is active, the baseline MPG is seasonally adjusted per day rather than held flat at the EPA rated MPG.
_Avoid_: Avoided gas cost, hypothetical fuel spend

**Winter MPG Degradation**:
Seasonal cold-weather efficiency loss applied to a comparison vehicle's EPA rated MPG during winter months (Nov–Mar, peaking in Jan/Feb/Dec with `0%` in Apr–Oct), scaled by the selected U.S. state climate tier and the comparison vehicle's powertrain (`Hybrid` `20%` default peak vs. `Gas` `12%` default peak, or a per-vehicle custom peak override in `0%–60%`), aligning comparison gas/hybrid fuel costs with real-world winter EV efficiency loss.
_Avoid_: Cold-weather penalty, winter range cut

**Net Fuel Savings**:
The net financial savings from driving electric during an **Observation Window**, defined as Gas Equivalent Cost minus (Home Charging Cost + Public Charging Cost).
_Avoid_: Gross gas savings, EV profit

**Comparison Benchmark**:
A saved or default-generated hypothetical vehicle (Gas `ICE`, Hybrid `HEV`, or comparison-only Plug-in Hybrid `PHEV`) ordered per garage EV to evaluate **Gas Equivalent Cost** and **Net Fuel Savings** across an **Observation Window**. Slot `0` anchors legacy per-car comparison metrics on Vehicle Details.
_Avoid_: Opponent slot, rival car, reference car

