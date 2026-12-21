// Local, scripted model for testing real RPC streaming and tool calls without credentials.
import {createServer} from 'node:http';
import {writeFileSync} from 'node:fs';
import {randomUUID} from 'node:crypto';
import {setTimeout as delay} from 'node:timers/promises';

export async function fixture(dir) {
  const server=createServer(async(req,res)=>{
    let body='';
    for await(const chunk of req)body+=chunk;
    let last,tools;
    try {
      const request=JSON.parse(body);
      last=request.messages.at(-1);
      tools=request.tools;
    } catch {res.writeHead(400).end();return}
    const text=typeof last?.content==='string'?last.content:last?.content?.[0]?.text||'';
    const session=/session|another chat/i.test(text);
    // Pi serializes history into one user message for compaction, without tools.
    const proposal=tools?.some(t=>t.function?.name==='phone_control')&&last?.role==='user'&&
      (session||/button|shortcut|card/i.test(text));
    res.writeHead(200,{'Content-Type':'text/event-stream'});
    const send=(delta,finish_reason=null)=>res.write(`data: ${JSON.stringify({
      id:'local',object:'chat.completion.chunk',model:'fixture',created:1,choices:[{index:0,delta,finish_reason}]
    })}\n\n`);
    send({role:'assistant'});
    if(proposal){
      const args=session?
        {kind:'session',title:'Theme review',label:'Review request',prompt:'Check the theme for browser compatibility.'}:
        {kind:'button',title:'Ready for a second look?',label:'Review changes',prompt:'Review my changes for browser compatibility.'};
      send({tool_calls:[{index:0,id:'call_'+randomUUID(),type:'function',function:{name:'phone_control',arguments:JSON.stringify(args)}}]});
      send({},'tool_calls');
    }else{
      const reply=last?.role==='tool'?'Check the suggestion below. You decide when to use it.':
        /compatibility/i.test(text)?'Sample review: guard localStorage access during server rendering. Test both dark and light themes.':
          'The connection is working. This reply is streaming through Pi RPC using the local test model. Try asking for a review button or another session.';
      for(const word of reply.split(' ')){
        send({content:word+' '});
        await delay(65);
      }
      send({},'stop');
    }
    res.end('data: [DONE]\n\n');
  });
  await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
  const local={api:'openai-completions',baseUrl:`http://127.0.0.1:${server.address().port}/v1`,
    apiKey:'fixture',models:[{id:'fixture',name:'Fixture',reasoning:false}]};
  writeFileSync(`${dir}/models.json`,JSON.stringify({providers:{local}}));
  return server;
}
