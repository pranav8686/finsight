(() => {
  const format = value => value == null ? "—" : value.toLocaleString("en-IN",{maximumFractionDigits:2});
  const time = stamp => new Date(stamp*1000).toLocaleString("en-IN",{timeZone:"Asia/Kolkata"})+" IST";
  const canvas = document.querySelector("#chart");
  if(canvas){
    const payload=JSON.parse(document.querySelector("#payload").textContent), bars=payload.bars;
    let index=bars.length-1;
    document.querySelector("#quote-date").textContent=payload.time ? "Market quote · "+time(payload.time) : "Market quote";
    function draw(){
      const w=canvas.clientWidth,h=canvas.clientHeight;
      if(!w||!h)return;
      const scale=devicePixelRatio||1;canvas.width=w*scale;canvas.height=h*scale;
      const ctx=canvas.getContext("2d");ctx.scale(scale,scale);
      const css=getComputedStyle(document.documentElement), color=k=>css.getPropertyValue(k);
      const left=68, width=Math.max(1,w-left-8), step=width/bars.length, top=10, height=h*.65;
      const min=Math.min(...bars.map(b=>b[3])),max=Math.max(...bars.map(b=>b[2])), vol=Math.max(1,...bars.map(b=>b[5]||0));
      const y=v=>top+(max-v)*height/(max-min||1),x=i=>left+(i+.5)*step;
      ctx.font="11px system-ui";
      for(let i=0;i<=3;i++){
        const v=min+(max-min)*i/3;
        ctx.fillStyle=color("--muted");ctx.fillText(format(v),1,y(v)+4);
        ctx.strokeStyle=color("--border");ctx.beginPath();ctx.moveTo(left,y(v));ctx.lineTo(w,y(v));ctx.stroke();
      }
      const line=document.querySelector("#style").value==="Line";
      bars.forEach((b,i)=>{
        ctx.fillStyle=ctx.strokeStyle=color(b[4]>=b[1]?"--mint":"--red");
        if(!line){
          ctx.beginPath();ctx.moveTo(x(i),y(b[2]));ctx.lineTo(x(i),y(b[3]));ctx.stroke();
          ctx.fillRect(x(i)-step*.3,Math.min(y(b[1]),y(b[4])),step*.6,Math.max(1,Math.abs(y(b[1])-y(b[4]))));
        }
        const size=h*.18*(b[5]||0)/vol;ctx.globalAlpha=.45;ctx.fillRect(x(i)-step*.3,h-size-3,step*.6,size);ctx.globalAlpha=1;
      });
      if(line){ctx.beginPath();bars.forEach((b,i)=>i?ctx.lineTo(x(i),y(b[4])):ctx.moveTo(x(i),y(b[4])));ctx.strokeStyle=color("--mint");ctx.stroke();}
      ctx.strokeStyle=color("--muted");ctx.setLineDash([2,4]);ctx.beginPath();ctx.moveTo(x(index),0);ctx.lineTo(x(index),h);ctx.stroke();
      const b=bars[index];document.querySelector("#bar").textContent=[time(b[0]),...["Open","High","Low","Close","Volume"].map((k,i)=>k+" "+format(b[i+1]))].join(" · ");
    }
    canvas.onpointermove=e=>{index=Math.min(bars.length-1,Math.max(0,Math.floor((e.offsetX-68)*bars.length/Math.max(1,canvas.clientWidth-76))));draw();};
    canvas.onkeydown=e=>{if(["ArrowLeft","ArrowRight"].includes(e.key)){e.preventDefault();index=Math.min(bars.length-1,Math.max(0,index+(e.key==="ArrowLeft"?-1:1)));draw();}};
    document.querySelector("#style").onchange=draw;new ResizeObserver(draw).observe(canvas);document.addEventListener("finsight-theme",draw);
  }
  async function section(key){
    const part=document.querySelector("#share-"+key),url=new URL(location.href);url.searchParams.set("section",key);
    try{
      const result=await (await fetch(url)).json();if(!result.data?.length)throw Error();
      part.replaceChildren();
      if(result.status==="cached")part.append("Cached · "+result.fetched);
      if(key==="news"){
        for(const story of result.data){const p=document.createElement("p"),a=document.createElement("a");a.href=story.url;a.textContent=story.title;p.append(a," · "+story.date);part.append(p);}
      }else{
        const t=document.createElement("table"),head=t.createTHead().insertRow();for(const label of ["Quarter ended","Revenue","Net income","Diluted EPS"]){const th=document.createElement("th");th.textContent=label;head.append(th);}
        const body=t.createTBody();for(const r of result.data){const tr=body.insertRow();for(const v of [r.period,format(r.revenue==null?null:r.revenue/1e7),format(r.income==null?null:r.income/1e7),format(r.eps)])tr.insertCell().textContent=v;}part.append(t);
      }
    }catch{part.textContent="No "+(key==="news"?"recent headlines":"quarterly results")+" available for this instrument.";}
  }
  for (const key of ["holders","dividends"]) {
    const target=document.querySelector("#share-"+key);
    const url=new URL(location.href);
    url.searchParams.set("section",key);
    fetch(url,{signal:AbortSignal.timeout(20000)}).then(response=>{
      if (!response.ok) throw Error();
      return response.text();
    }).then(html=>{target.innerHTML=html;}).catch(()=>{target.textContent="Provider data unavailable.";});
  }
  section("news");section("earnings");
})();
