# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --brief: everything to start with, on one page."""
import inspect

from driver import inventory, modules, project, steps
from driver.home import HOME
from running.remedies import line, ToDo
from driver.valid import load

NEEDS = ('project',)    # from find-project (parts/association.py)

def brief(a):
    """Everything to start with. The lists are made from what is there, so they are never out of date."""
    its = project.Project(a.project)
    its.app    # reads the project's own steps
    print((HOME / 'BRIEF.md').read_text(encoding='utf8'))
    print(f'PROJECT {its.said.get("name") or its.folder.name} ({its.folder})\n\nTESTS')
    for path in sorted((its.folder / 'tests').glob('*.yaml')):
        try: print(f'  {path.stem}: {load(path)["name"]}')
        except Exception as e: print(f'  {path.stem}: not in order: {type(e).__name__}')
    print('\nLISTS')
    for path in sorted((its.folder / 'lists').glob('*.yaml')): print(f'  {path.stem}: {(load(path) or {}).get("name", "")}')
    print('\nSTEPS (what a step is given, then its options; = has a value already)')
    for name, do in sorted(steps.STEPS.items()):
        given, *options = list(inspect.signature(do).parameters.values())[1:]
        shown = ', '.join(o.name.replace('_', ' ') + ('' if o.default is o.empty else '=') for o in options)
        about = (do.__doc__ or '').strip().split('\n')[0]
        print(f'  {name}' + ('' if given.name == '_' else f': {given.name}') + (f'  ({shown})' if shown else '') + (f'  {about}' if about else ''))
    print('\nMODULES\n' + '\n'.join(modules.told()))
    if its.out_of_order: print(f'  app.py of the project: OUT OF ORDER: {its.out_of_order}')
    print('\n' + inventory.report(its))
    print('\nOPEN\n' + ('\n'.join(line(x) for x in ToDo(a.out, {}).items) or 'nothing'))


def do(a): brief(a)
