const model = JSON.parse(document.querySelector("#model").textContent);
const byId = id => document.getElementById(id);
const fmt = new Intl.NumberFormat("en-IN",{style:"currency",currency:"INR"});
const money = paise => fmt.format(paise/100);
const weight = value => (model.total ? 100*value/model.total : 0).toFixed(2)+"%";
function line(label,value){
  const row=document.createElement("div"), term=document.createElement("dt"), result=document.createElement("dd");
  term.textContent=label;
  result.textContent=value;
  row.append(term,result);
  return row;
}
function update(){
  const input=byId("budget"), valid=input.value!=="" && input.validity.valid;
  const budget=valid ? Math.round(input.valueAsNumber*100) : 0;
  const units=Math.floor(Math.min(model.cash,budget)/model.price);
  const cost=units*model.price;
  byId("fill").textContent=valid ? units+" whole shares for "+money(cost)+(budget>model.cash?" · Limited by available cash":"") : "Enter a positive amount or zero, using up to two decimals.";
  const exposure=model.direct+model.indirect;
  byId("comparison").replaceChildren(line("Cash remaining",money(model.cash-cost)),line("Known stock weight",weight(exposure)+" → "+weight(exposure+cost)),line("Direct sector weight",weight(model.sector)+" → "+weight(model.sector+cost)));
  const shock=Number(byId("shock").value);
  byId("pct").textContent=shock+"%";
  byId("loss").replaceChildren(line("Loss before purchase",money(exposure*shock/100)),line("Loss after purchase",money((exposure+cost)*shock/100)),line("Additional loss",money(cost*shock/100)));
}
byId("budget").addEventListener("input",update);
byId("shock").addEventListener("input",update);
update();
