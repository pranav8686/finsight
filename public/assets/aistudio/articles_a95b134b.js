(() => {
  const list=document.querySelector("#article-list"), search=document.querySelector("#article-search");
  const button=document.querySelector("#refresh-news"), message=document.querySelector("#news-message");
  function filter(){
    const cards=[...list.querySelectorAll("[data-story]")];
    for(const card of cards) card.hidden=!card.textContent.toLowerCase().includes(search.value.trim().toLowerCase());
    message.textContent=cards.length && cards.every(card=>card.hidden) ? "No matching headlines." : "";
  }
  function dates(){
    for(const time of list.querySelectorAll("time")) time.textContent=new Date(time.dateTime).toLocaleString("en-IN",{timeZone:"Asia/Kolkata",dateStyle:"medium",timeStyle:"short"})+" IST";
  }
  async function refresh(){
    if(button.disabled)return;
    button.disabled=true;
    try {
      const url=new URL(location.href);url.searchParams.set("fragment","1");
      const response=await fetch(url,{signal:AbortSignal.timeout(15000)});
      if(!response.ok)throw Error();
      list.innerHTML=await response.text();dates();filter();
    } catch {message.textContent="Refresh failed. Showing the previous headlines.";}
    finally {button.disabled=false;}
  }
  search.oninput=filter;button.onclick=refresh;dates();
  setInterval(()=>{if(!document.hidden)refresh();},120000);
})();
