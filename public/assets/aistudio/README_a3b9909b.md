# FinSight Investing Studio

Run `run.bat` on Windows or `sh run.sh` on macOS/Linux. Open [FinSight](http://127.0.0.1:5000). The studio uses Flask and SQLite for its virtual trading ledger, price alerts and market replay.

Run `python app.py` with the full dependencies and configured MySQL database to also open the extended market explorer at `/explore`. See the project README for the judging walkthrough and setup details.

## India Market Intelligence

Open **Research** from the trading studio. Quotes, news, quarterly results and NAVs are requested independently. Providers can return delayed or incomplete results. Each quote shows its as-of time, and cached data is labeled. Use the **Try a sample headline** button to demo an event without any provider credentials.

- **Quotes:** Yahoo Finance for the local educational demo. Use an appropriately licensed feed for public display.
- **Quarterly results:** Install the optional adapter with `python -m pip install yfinance`. Search by NSE symbol. Totals are displayed in crore and EPS in rupees for the Indian listings.
- **News:** Set `FINSIGHT_NEWS_API_KEY` in the launch environment for the NewsAPI adapter. Article timestamps come from the publisher feed. The free developer plan delays articles and is for development and testing.
- **GIFT Nifty:** Set `FINSIGHT_GIFT_URL` to the HTTPS endpoint of an authorized provider or normalization service you operate. It should return JSON fields `value`, `change_pct`, `as_of` (ISO 8601 with time zone), and `contract`. Use `FINSIGHT_GIFT_TOKEN` if the endpoint expects a bearer token. The app displays Feed setup until configured.
- **Mutual funds:** Search the published AMFI NAV file and compare three scheme NAVs with their dates.
- **Brokerage:** The calculator estimates per-order equity delivery brokerage. Its official broker links show the full charges.

**Research demo:** Open Research, try the sample energy headline, then use **Test portfolio impact** to open the Scenario Lab. Build a paper position and run the scenario again to see the estimated change in portfolio equity.

## Portfolio Replay and Fund X-Ray

Open **Portfolio Replay → Judge demo** for an offline comparison. Play the scenario, edit the revised quantities, review the holding-level attribution, then export a CSV or print the summary. The simulation compares equal starting equity and treats unallocated capital as cash. **My paper portfolio** reads the existing ledger without changing it.

- **Import holdings:** Download the `symbol,quantity` template, enter supported FinSight symbols, specify cash and preview. The import is for analysis only.
- **Historical replay:** Use `date,symbol,close` for 2–60 sessions. Include every allocated asset on each date. FinSight uses your closing prices and does not fetch a historical event automatically.
- **Fund X-Ray:** Upload `fund,symbol,sector,weight` for exactly two funds. Weight is a percentage of the entire fund. Optionally supply `date,fund,nav,expense_ratio` with matching fund names to compare rolling 90-day NAV returns, drawdown and disclosed expense ratios. The built-in demo uses illustrative fund names and weights.

The Research page links eligible headlines to Portfolio Replay. Yahoo Finance and AMFI availability and configured NewsAPI and GIFT Nifty access still determine which external data is available.

## Wallet and tax

Open **Wallet & tax** for the replay balance sheet. Deposit virtual cash, trade in Explore, then withdraw available cash. The balance sheet checks cash plus holdings against net contributions plus realized and unrealized profit. The reserve input's percentage is a scenario assumption. The separate salary calculator compares FY 2025–26 old and new regimes.

Razorpay test checkout uses the server environment variables `RAZORPAY_KEY_ID` and `RAZORPAY_KEY_SECRET`. Use a matched test key pair from the Razorpay dashboard and restart the Flask process after configuration. The checkout credits the replay wallet after the server verifies the signature and captured INR payment. Paper deposits and withdrawals also work offline.
