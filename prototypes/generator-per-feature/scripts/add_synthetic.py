# usage: python3 -I add_synthetic.py <project> <single|perfeature> <count>
# PROTOTYPE: adds <count> synthetic features synthNN to inbound-http-jsonapi (one GET each), with record, Receiver,
# booted test, spec entries and pom entries for the given layout.
import sys, os, re
proj, layout, count = sys.argv[1], sys.argv[2], int(sys.argv[3])
mod = os.path.join(proj, 'inbound-http-jsonapi')
spec = os.path.join(mod, 'src/main/openapi/inbound-http-jsonapi.yaml')
pom = os.path.join(mod, 'pom.xml')
s = open(spec).read(); p = open(pom).read()
tags = paths = schemas = mappings = execs = ''
for i in range(1, count + 1):
    f = 'synth%02d' % i; X = 'Synth%02d' % i
    tags += f'  - name: {X}\n    description: Synthetic feature {f} (PROTOTYPE).\n'
    paths += (f'  /api/{f}:\n    get:\n      tags: [{X}]\n      operationId: {f}\n      summary: Synthetic.\n'
              f'      responses:\n        \'200\':\n          description: The view.\n          content:\n'
              f'            application/json:\n              schema: {{$ref: \'#/components/schemas/{X}View\'}}\n')
    schemas += f'    {X}View:\n      type: object\n      required: [name]\n      properties:\n        name: {{type: string}}\n'
    mappings += f'            {X}View=org.acme.shop.feature.{f}.{X}View,\n'
    execs += (f'          <execution>\n            <id>contracts-{f}</id>\n            <goals><goal>generate</goal></goals>\n'
              f'            <configuration>\n              <apisToGenerate>{X}</apisToGenerate>\n'
              f'              <apiPackage>org.acme.shop.feature.{f}</apiPackage>\n            </configuration>\n          </execution>\n')
    pkg = os.path.join(mod, 'src/main/java/org/acme/shop/feature', f); os.makedirs(pkg, exist_ok=True)
    open(os.path.join(pkg, f'{X}View.java'), 'w').write(f'package org.acme.shop.feature.{f};\n\npublic record {X}View(String name) {{\n}}\n')
    imp = f'import org.acme.shop.cross.jsonapi.{X}Contract;\n' if layout == 'single' else ''
    open(os.path.join(pkg, f'{X}Receiver.java'), 'w').write(
        f'package org.acme.shop.feature.{f};\n\n{imp}import jakarta.ws.rs.core.Response;\n\n'
        f'public class {X}Receiver implements {X}Contract {{\n    @Override\n    public Response {f}() {{\n'
        f'        return Response.ok(new {X}View("{f}")).build();\n    }}\n}}\n')
    tpkg = os.path.join(proj, 'app-server/src/test/java/org/acme/shop/feature', f); os.makedirs(tpkg, exist_ok=True)
    open(os.path.join(tpkg, f'{X}ReceiverTest.java'), 'w').write(
        f'package org.acme.shop.feature.{f};\n\nimport io.quarkus.test.junit.QuarkusTest;\nimport org.junit.jupiter.api.Test;\n\n'
        f'import static io.restassured.RestAssured.given;\nimport static org.hamcrest.Matchers.is;\n\n'
        f'@QuarkusTest\nclass {X}ReceiverTest {{\n    @Test\n    void answers() {{\n'
        f'        given().when().get("/api/{f}").then().statusCode(200).body("name", is("{f}"));\n    }}\n}}\n')
s = s.replace('\npaths:\n', '\n' + tags.rstrip('\n') + '\npaths:\n', 1) if False else re.sub(r'\npaths:\n', lambda m: '\n' + tags + 'paths:\n', s, count=1)
s = s.replace('\ncomponents:\n', '\n' + paths + 'components:\n', 1)
s = s.rstrip('\n') + '\n' + schemas
open(spec, 'w').write(s)
p = p.replace('            ReservationRequest=', mappings + '            ReservationRequest=', 1)
if layout == 'perfeature':
    p = p.replace('        </executions>', execs + '        </executions>', 1)
open(pom, 'w').write(p)
print('added', count, 'features,', layout)
