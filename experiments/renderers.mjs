// Headless protocol comparison. See V3-research.md for isolated installation.
import assert from 'node:assert/strict';
import {MessageProcessor, basicCatalog, STRICT_VALIDATION} from '@a2ui/web_core/v0_9';
import {createStreamingParser, createLibrary, defineComponent, evaluateRoot, createStore} from '@openuidev/lang-core';
import {z} from 'zod';

const statuses=['Starting','Running','Reply ready'];
const surfaceId='review';
const actions=[];
const processor=new MessageProcessor([basicCatalog],event=>actions.push(event),{validationConfig:STRICT_VALIDATION});
const update=(type,fields)=>processor.processMessages({version:'v0.9',[type]:{surfaceId,...fields}});
update('createSurface',{catalogId:basicCatalog.id});
update('updateComponents',{components:[
  {id:'root',component:'Column',children:['name','status','open']},
  {id:'name',component:'Text',text:'Theme review'},
  {id:'status',component:'Text',text:{path:'/status'}},
  {id:'open',component:'Button',child:'label',action:{event:{name:'session.open'}}},
  {id:'label',component:'Text',text:'Open session'}
]});
const surface=processor.getSurface(surfaceId);
const status=surface.dataModel.getSignal('/status');
for(const value of statuses){
  update('updateDataModel',{path:'/status',value});
  assert.equal(status.value,value);
}
assert.equal(actions.length,0);
await surface.dispatchAction({name:'session.open'},'open');
assert.equal(actions[0].surfaceId,surfaceId);
assert.equal(actions[0].name,'session.open');
const errors=processor.processMessagesWithErrors({version:'v0.9',updateComponents:{surfaceId,components:[{id:'root',component:'Unknown'}]}});
assert.equal(errors[0].error.code,'VALIDATION_FAILED');
processor.dispose();
console.log('A2UI: three updates, one explicit open event, unknown component rejected');

// OpenUI uses our own component definition; the controller resolves the action.
const props=z.object({name:z.string(),status:z.string(),action:z.string()});
const library=createLibrary({root:'SessionCard',components:[defineComponent({name:'SessionCard',props})]});
const parser=createStreamingParser(library.toJSONSchema(),'SessionCard');
const source='root = SessionCard("Theme review", $status, "session.open")';
const partial=parser.set(source.slice(0,-6));
assert.ok(partial.meta.incomplete && partial.root.partial);
const result=parser.set(source,true);
assert.ok(!result.meta.incomplete && !result.root.partial);
assert.deepEqual(result.meta.errors,[]);
const store=createStore();
for(const value of statuses){
  store.set('$status',value);
  const card=evaluateRoot(result,{library,ctx:{getState:store.get}});
  assert.deepEqual(props.parse(card.props),{name:'Theme review',status:value,action:'session.open'});
}
store.dispose();
console.log('OpenUI: partial action',JSON.stringify(partial.root.props.action),'withheld, three evaluated states');
