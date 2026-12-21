import {changes} from './changes.ts';
import {resources} from './resources.ts';

export async function extra(action:string,body:object,session:any,rpc:Function,dir:string,demo:boolean) {
  switch (action) {
    case 'changes': return changes(process.cwd());
    case 'tree':
    case 'branch':
    case 'fork': return (await import('./tree.ts')).tree(action,body,session,rpc,dir,demo);
    case 'resources':
    case 'paths':
    case 'usage':
    case 'compact': return resources(action,body,session,rpc,dir,demo);
  }
}
