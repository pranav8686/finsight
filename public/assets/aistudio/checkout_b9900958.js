const payButton = document.querySelector("#checkout");
const cashForm = document.querySelector("#cash-form");
const paymentStatus = document.querySelector("#payment-status");
async function postPayment(url, fields) {
  const response = await fetch(url, {method:"POST", body:new URLSearchParams(fields)});
  if (!response.ok) throw new Error(response.status === 409 ? "Capture is pending." : "Checkout could not be confirmed.");
  return response.json();
}
payButton.addEventListener("click", async () => {
  if (!cashForm.reportValidity()) return;
  if (Number(cashForm.amount.value) < 1) { paymentStatus.textContent = "Test checkout starts at ₹1."; return; }
  const csrf = cashForm.csrf.value;
  payButton.disabled = true;
  const retryKey = "finsight-test-checkout-" + csrf;
  async function confirm(details) {
    await postPayment(payButton.dataset.verify, {...details, csrf});
    sessionStorage.removeItem(retryKey);
    window.location.reload();
  }
  try {
    const pending = sessionStorage.getItem(retryKey);
    if (pending) { await confirm(JSON.parse(pending)); return; }
    if (!window.Razorpay) throw new Error("Razorpay checkout could not load.");
    const order = await postPayment(payButton.dataset.order, {csrf, amount:cashForm.amount.value});
    new Razorpay({...order, currency:"INR", name:"FinSight paper wallet", description:"Test deposit",
      modal:{ondismiss:() => {payButton.disabled = false;}},
      handler:async details => {
        sessionStorage.setItem(retryKey, JSON.stringify(details));
        try { await confirm(details); }
        catch (e) {paymentStatus.textContent = e.message + " Retry confirmation."; payButton.disabled = false;}
      }
    }).open();
  } catch (e) {paymentStatus.textContent = e.message; payButton.disabled = false;}
});
