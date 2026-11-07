import { readFileSync } from 'fs';
import { resolve } from 'path';
import { Collections, RestaurantFields, UserFields, UserRoles, VisitFields } from '../src/firestoreNames';

const KOTLIN_DIR = resolve(__dirname, '../../app/src/main/kotlin/com/elotmanik/driverbreak/core');

/** String values of `const val` entries in a Kotlin `object`, skipping templates. */
function kotlinObjectValues(file: string, objectName: string): string[] {
  const source = readFileSync(resolve(KOTLIN_DIR, file), 'utf8');
  const body = source.match(new RegExp(`object ${objectName} \\{([\\s\\S]*?)\\n\\}`));
  if (!body) {
    throw new Error(`object ${objectName} not found in ${file}`);
  }
  return [...body[1].matchAll(/const val \w+ = "([^"$]+)"/g)].map((m) => m[1]).sort();
}

function sortedValues(names: Record<string, string>): string[] {
  return Object.values(names).sort();
}

describe('Firestore names match the Android app', () => {
  test('collectionNamesMatchApp', () => {
    expect(sortedValues(Collections)).toEqual(kotlinObjectValues('firebase/FirestoreNames.kt', 'FirestoreCollections'));
  });

  test('userFieldsMatchApp', () => {
    expect(sortedValues(UserFields)).toEqual(kotlinObjectValues('firebase/FirestoreNames.kt', 'UserFields'));
  });

  test('restaurantFieldsMatchApp', () => {
    expect(sortedValues(RestaurantFields)).toEqual(kotlinObjectValues('firebase/FirestoreNames.kt', 'RestaurantFields'));
  });

  test('visitFieldsMatchApp', () => {
    expect(sortedValues(VisitFields)).toEqual(kotlinObjectValues('firebase/FirestoreNames.kt', 'VisitFields'));
  });

  test('userRolesMatchApp', () => {
    const source = readFileSync(resolve(KOTLIN_DIR, 'model/UserRole.kt'), 'utf8');
    const appRoles = [...source.matchAll(/^\s+[A-Z]+\("(\w+)"\)/gm)].map((m) => m[1]).sort();
    expect(sortedValues(UserRoles)).toEqual(appRoles);
  });
});
